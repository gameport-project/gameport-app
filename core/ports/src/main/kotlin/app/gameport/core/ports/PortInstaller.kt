package app.gameport.core.ports

import android.content.Context
import android.content.Intent
import android.os.Build
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.Localized
import app.gameport.core.catalog.ManifestValidator
import app.gameport.core.catalog.PathPattern
import app.gameport.core.catalog.primaryGame
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.VerifyFile
import app.gameport.core.catalog.inLanguage
import app.gameport.core.catalog.assetPatternFor
import app.gameport.core.install.DownloadMeter
import app.gameport.core.install.ForegroundWork
import app.gameport.core.install.PackageGateway
import app.gameport.core.install.SpeedMeter
import app.gameport.core.install.UpdateGate
import app.gameport.core.model.InstallStep
import app.gameport.core.steam.GameDownloader
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.DepotFile
import app.gameport.core.steam.session.DepotListing
import app.gameport.core.steam.session.SteamAppFiles
import app.gameport.core.steam.session.SteamDepot
import app.gameport.core.steam.session.SteamSessionHolder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import android.os.Environment
import java.io.IOException
import java.util.Locale
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Where a port's installation stands. */
sealed interface PortInstallState {
    data object Resolving : PortInstallState

    data class Downloading(val progress: Float, val bytesPerSecond: Long, /** Its author calls this version a pre-release. */ val preRelease: Boolean = false) : PortInstallState

    /** The APK is downloaded and being checked against what the catalog says it must be. */
    data object Checking : PortInstallState

    /** Handed to Android, which may ask the player to confirm: [step] and [progress] say where that is, as for a game. */
    data class Installing(val step: InstallStep = InstallStep.WORKING, val progress: Float = 0f) : PortInstallState

    /** A game of Steam is being downloaded for the port: [source] of [total], counting from 1. [checking] while the files already there are looked at. */
    data class FetchingData(val source: String, val index: Int, val total: Int, val progress: Float, val bytesPerSecond: Long, val checking: Boolean, val sourceId: String = "") : PortInstallState

    /** The downloaded files are being put where the port reads them. */
    data object PlacingData : PortInstallState

    /** The files of the player's own copy are being copied where the port reads them. */
    data class CopyingData(val progress: Float) : PortInstallState

    /** [game]: the one it is about, when the port plays several. [file] is not there, and [alsoIn] is a game of the port that has it. */
    data class Failed(val error: PortError, val game: Localized? = null, val file: String? = null, val alsoIn: Localized? = null) : PortInstallState
}

enum class PortError {
    NOT_INSTALLABLE, OFFLINE, NO_RELEASE, DOWNLOAD, UNREADABLE, CORRUPT, WRONG_PACKAGE, WRONG_SIGNER, INSTALL_REFUSED,

    /** The files come from Steam and there is no account signed in. */
    NOT_SIGNED_IN,

    /** The folder the port reads is out of reach until the access to all files is allowed. */
    NEEDS_STORAGE_ACCESS,

    /** The installation Android asks to confirm was declined, or was not answered in time. */
    NOT_CONFIRMED,

    /** Steam would not give the files of a game: the account does not own it. */
    NOT_OWNED,

    /** The game has none of the files the port reads on that branch. */
    NO_FILES,
    NOT_ENOUGH_SPACE,
    DATA_FAILED,

    /** Steam gave the game without a file the port needs. */
    GAME_INCOMPLETE,

    /** GitHub gives no more answers for a while. */
    TOO_MANY_REQUESTS,

    /** The folder the player chose holds none of the files the port reads for that game. */
    MANUAL_NOT_FOUND,

    /** The folder holds the game, but not all of it. */
    MANUAL_INCOMPLETE,

    /** The folder the player chose and the one the port reads are one inside the other, so that a copy would write over what it reads. */
    MANUAL_OVERLAP,

    /** GamePort is installing its own update. */
    APP_UPDATING,

    /** Anything that was not foreseen. */
    UNEXPECTED,
}

/** The steps of an install, without how far each has got. */
enum class PortPhase { RESOLVING, DOWNLOADING, CHECKING, INSTALLING, FETCHING, PLACING, COPYING, FAILED }

internal val PortInstallState.phase: PortPhase
    get() = when (this) {
        PortInstallState.Resolving -> PortPhase.RESOLVING
        is PortInstallState.Downloading -> PortPhase.DOWNLOADING
        PortInstallState.Checking -> PortPhase.CHECKING
        is PortInstallState.Installing -> PortPhase.INSTALLING
        is PortInstallState.FetchingData -> PortPhase.FETCHING
        PortInstallState.PlacingData -> PortPhase.PLACING
        is PortInstallState.CopyingData -> PortPhase.COPYING
        is PortInstallState.Failed -> PortPhase.FAILED
    }

/** What each install is doing, told once for a whole download. */
internal fun Flow<Map<String, PortInstallState>>.phases(): Flow<Map<String, PortPhase>> = map { states -> states.mapValues { (_, state) -> state.phase } }.distinctUntilChanged()

/**
 * Installs a port from the catalog: finds the APK in the latest release of the project, downloads it, checks that it is the package and
 * has the signature the manifest names, and only then hands it to Android. Nothing of a port that fails a check is kept or installed.
 */
@Singleton
class PortInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val packages: PackageGateway,
    private val foreground: ForegroundWork,
    private val sessions: SteamSessionHolder,
    private val auth: SteamAuthRepository,
    private val downloader: GameDownloader,
    private val dataStore: PortDataStore,
    private val catalog: app.gameport.core.catalog.PortCatalog,
    private val settings: app.gameport.core.settings.UserSettings,
    private val gate: UpdateGate,
    private val ownership: PortOwnership,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = PortJobs(scope, foreground, onFailed = ::failed, onStopped = ::stopped)
    private val journal = PlacementJournal(File(context.filesDir, "ports-placing"))
    private val placer = PortPlacer(journal, record = ::recordPlaced)
    private val _states = MutableStateFlow<Map<String, PortInstallState>>(emptyMap())
    private val client = OkHttpClient.Builder().followRedirects(true).build()

    /** The installs in progress, or failed, by port id. A port that is not there is not being installed. */
    val states: StateFlow<Map<String, PortInstallState>> = _states.asStateFlow()

    private val _requested = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    /** The sources (games) each install in progress was asked for, so a page can say which game it is about, not only which port. */
    val requested: StateFlow<Map<String, Set<String>>> = _requested.asStateFlow()

    private val _plans = MutableStateFlow<Map<String, PortPlan>>(emptyMap())

    /** The parts of each install in progress, or failed, by port id. */
    val plans: StateFlow<Map<String, PortPlan>> = _plans.asStateFlow()

    /** What each install is doing, without how far it has got: what is on the device can only have changed when this does. */
    val phases: Flow<Map<String, PortPhase>> = _states.phases()

    /** The version the installed port says it is, or null when it is not installed. */
    fun installedVersion(manifest: PortManifest): String? = manifest.apk.packageName?.let(packages::versionNameOf)

    /** Where the player can put the files of a game that do not come from Steam, for GamePort to find them and put them where the port reads them. Only made once it is looked into. */
    fun dropFolder(manifest: PortManifest): File = File(Environment.getExternalStorageDirectory(), "Download/GamePort/${manifest.id}")

    /** Where the files of a game of the port came from, `steam` or `manual`, or null when not known. */
    fun originOf(portId: String, sourceId: String): String? =
        dataStore.origin(portId, sourceId) ?: if (sourceId in dataStore.fetched(portId)) "steam" else null

    fun isInstalled(manifest: PortManifest): Boolean = manifest.apk.packageName?.let(packages::isInstalled) == true

    /** The ids of the ports of [manifests] that are installed on this device, kept up to date when apps come and go. */
    fun observeInstalled(manifests: List<PortManifest>): Flow<Set<String>> = packages.packageChanges()
        .onStart { emit(Unit) }
        .map { manifests.filter(::isInstalled).map { it.id }.toSet() }

    fun launchIntent(manifest: PortManifest, immersive: Boolean): Intent? = manifest.apk.packageName?.let { packages.launchIntent(it, immersive) }

    /**
     * The ids of the games of [manifest] whose files are where the port reads them: those GamePort put there, as long as they are still there
     * (the player may have removed them), and those found there whoever put them. A port that GamePort does not place files for says none.
     */
    fun gamesPresent(manifest: PortManifest): Set<String> {
        val data = manifest.data ?: return emptySet()
        val destination = PortDestination.resolve(data.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory()) ?: return emptySet()
        val fetched = dataStore.fetched(manifest.id)
        val steam = data.sources.filter { it.type == "steam" }
        // The port makes folders of its own (its settings, its saves), often with the name of the game's: a folder that is not empty proves
        // nothing. A game is there when GamePort put it there and it is still there, or, for a port with one game, when a file only the game
        // has (the manifest's `verify`) is there.
        // Neither says anything of a game whose files were still being placed when it was last worked on.
        val checked = data.verify.isNotEmpty() && data.verify.all { UserFiles.isTheGame(destination.folder, it) }
        return steam.filter { UserFiles.missingKeyFiles(it, data.verify, destination.folder).isEmpty() }.filter { !journal.isUnfinished(manifest.id, it.id) && !cutBefore(manifest, it, destination.folder, checked) }
            .filter { (it.id in fetched && intact(destination.folder, manifest.id, it)) || (steam.size == 1 && checked) }.map { it.id }.toSet()
    }

    /** The games GamePort put in place that lack a file the port needs, by id of source. */
    fun lackingFiles(manifest: PortManifest): Map<String, LackingFile> {
        val data = manifest.data ?: return emptyMap()
        val folder = PortDestination.resolve(data.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory())?.folder ?: return emptyMap()
        val fetched = dataStore.fetched(manifest.id)
        return data.sources.filter { it.type == "steam" && it.id in fetched }.mapNotNull { source -> UserFiles.lacking(data, source, folder, fetched)?.let { source.id to it } }.toMap()
    }

    /** The files only the player can bring that are not known to be there, with the games of Steam in [present] on the device. */
    fun toProvide(manifest: PortManifest, present: Set<String>): List<PortNeed> {
        val destination = PortDestination.resolve(manifest.data?.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory())
        // Without the access to all files, what others wrote does not show at all.
        return UserFiles.missing(manifest, present, destination?.folder, readable = hasAllFilesAccess())
    }

    /** Below Android 11 there is no such access to ask for, nor a settings page to send the player to. */
    private fun hasAllFilesAccess(): Boolean = app.gameport.core.install.SharedStorageAccess.granted(context)

    /** Whether the version of the port on this device is one its author calls a pre-release. */
    fun isPreRelease(portId: String): Boolean = dataStore.isPreRelease(portId)

    private fun stagedRoot(): File = context.getExternalFilesDir("ports") ?: File(context.filesDir, "ports")

    /** Every place the downloads can be: the storage of the first can be missing, or come back. */
    private fun stagedRoots(): List<File> = listOfNotNull(context.getExternalFilesDir("ports"), File(context.filesDir, "ports"))

    private fun stagedFolder(portId: String, sourceId: String): File =
        OwnedFolders.child(stagedRoot(), portId)?.let { OwnedFolders.child(it, sourceId) } ?: throw IOException("no folder of its own for the downloads of $portId/$sourceId")

    /** Forgets the downloads of a game, once its files were taken [from] them. */
    private fun removeStaged(portId: String, sourceId: String, from: File) {
        if (!OwnedFolders.removeAround(portId, sourceId, from, stagedRoots())) android.util.Log.w(TAG, "$portId: ${from.path} is not in the downloads of $sourceId, it is left alone")
    }

    /** Removes what is kept of the downloads of a game that has nothing for the port. What was being placed from them is left for the placement to end. */
    private fun forgetDownloads(portId: String, sourceId: String) {
        if (journal.isUnfinished(portId, sourceId)) return
        removeStaged(portId, sourceId, stagedFolder(portId, sourceId))
        dataStore.setStaging(portId, sourceId, false)
    }

    /**
     * Whether the placement of [source] was cut off by a GamePort that did not write it down: the folder of the port has its file to verify, nothing was recorded as placed, and the
     * rest of the game, which the port does not have, is still in the downloads. A download begun since then is written down, and is not that.
     */
    private fun cutBefore(manifest: PortManifest, source: DataSource, folder: File, checked: Boolean): Boolean {
        if (manifest.data?.sources.orEmpty().count { it.type == "steam" } != 1) return false
        val staged = runCatching { stagedFolder(manifest.id, source.id) }.getOrNull() ?: return false
        return cutByEarlier(checked, source.id in dataStore.fetched(manifest.id), dataStore.isStaging(manifest.id, source.id), staged, folder, source)
    }

    /** Writes down the placement an earlier GamePort was cut off in, so that it is not taken for whole while it is repaired. */
    private fun adoptCut(manifest: PortManifest) {
        val data = manifest.data ?: return
        val folder = PortDestination.resolve(data.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory())?.folder ?: return
        val checked = data.verify.isNotEmpty() && data.verify.all { UserFiles.isTheGame(folder, it) }
        data.sources.filter { it.type == "steam" && !journal.isUnfinished(manifest.id, it.id) && cutBefore(manifest, it, folder, checked) }.forEach {
            android.util.Log.i(TAG, "${manifest.id}: the files of ${it.id} were still being placed when GamePort was stopped, they are fetched again")
            journal.write(Placement(manifest.id, it.id, stagedFolder(manifest.id, it.id).path, manual = false, resumable = false))
        }
    }

    /**
     * Whether what GamePort put there for [source] is still there, whole: each file it recorded, as far as a look at some of them tells (the
     * biggest ones and a spread through the others, as a game has thousands). A game placed before sizes were recorded is looked at as before.
     */
    private fun intact(folder: File, portId: String, source: app.gameport.core.catalog.DataSource): Boolean {
        val placed = recordedFiles(portId, source) ?: return FilePlacement.isPresent(folder, source.include, source.rename)
        val sample = placed.sortedByDescending { it.second }.take(8) + placed.filterIndexed { index, _ -> index % maxOf(1, placed.size / 24) == 0 }
        return sample.all { (path, size) -> File(folder, path).let { it.isFile && it.length() == size } }
    }

    /** What was recorded as placed for the game. Not from the time its files went into a folder the port does not read: that says nothing of where it reads. */
    private fun recordedFiles(portId: String, source: DataSource): List<Pair<String, Long>>? {
        val dropped = source.rename.filterValues { it.isEmpty() }.keys
        return dataStore.placed(portId, source.id)?.filterNot { (path, _) -> '/' in path && dropped.any { it.equals(path.substringBefore('/'), ignoreCase = true) } }?.takeIf { it.isNotEmpty() }
    }

    /** The sources of Steam of [manifest] whose files are not yet where the port reads them. */
    fun missingSteamSources(manifest: PortManifest): List<String> =
        gamesPresent(manifest).let { present -> manifest.data?.sources.orEmpty().filter { it.type == "steam" }.map { it.id }.filter { it !in present } }

    /**
     * Installs the port (not with [filesOnly], for a port installed by other means), then fetches the files of the Steam games in [chosen] and puts them where the port reads them. Each step is only
     * done if it is not done already: a port that is installed goes straight to its files, and a game already fetched is not fetched again.
     */
    fun install(manifest: PortManifest, platformId: String?, chosen: Set<String> = emptySet(), filesOnly: Boolean = false, refresh: Boolean = false) =
        start(PortDataStore.Pending(manifest.id, platformId, chosen, filesOnly, refresh), manifest, follows = true)

    /** [follows]: when the port is being worked on, the request waits for the end of it. Otherwise it is dropped. */
    private fun start(request: PortDataStore.Pending, manifest: PortManifest, follows: Boolean): Unit = synchronized(queued) {
        val id = manifest.id
        if (jobs.isActive(id)) {
            if (!follows) return
            // Another game of the port asked for while one is downloading: it follows, and what is already there (the game both need) is not
            // downloaded again.
            queued[id] = QueuedInstall(manifest, queued[id]?.request?.with(request) ?: request)
            // The games asked for meanwhile are listed, waiting for their turn.
            plan(id) { current -> manifest.steamSources(request.chosen - dataStore.fetched(id)).fold(current) { plan, source -> plan.with(source.id, source.label) } }
            // Kept with what is going on, which is not done: closed now, GamePort goes on with both, the app of the port included.
            dataStore.markPending(dataStore.pendingOf(id)?.with(request) ?: request)
            return
        }
        again[id] = { start(request, manifest, follows = true) }
        if (gate.updating.value) return set(id, PortInstallState.Failed(PortError.APP_UPDATING))
        cancelled -= id
        // Remembered until it ends: a download left half done goes on when GamePort is opened again, as those of games do.
        dataStore.markPending(request)
        jobs.start(id, then = { followUp(id) }) {
            clear(id)
            _requested.update { it + (id to request.chosen) }
            try {
                run(manifest, request.platformId, request.chosen, request.filesOnly, request.refresh)
            } finally {
                OwnedFolders.removeChild(File(context.cacheDir, "ports"), id)
            }
            // Stopped while it was asking something that takes a stop for a refusal: it did not fail, and goes on when GamePort is opened again.
            currentCoroutineContext().ensureActive()
            // One that waits is still in what is remembered.
            if (_states.value[id] is PortInstallState.Failed) giveUp(id) else synchronized(queued) { if (id !in queued) dataStore.clearPending(id) }
        }
    }

    private class QueuedInstall(val manifest: PortManifest, val request: PortDataStore.Pending)

    private val queued = HashMap<String, QueuedInstall>()

    /** What to do again when the player asks for another try, by port. */
    private val again = java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

    /** The next one only follows a success: after a failure the player sees why, and asks again. */
    private fun followUp(id: String): Unit = synchronized(queued) {
        val next = queued.remove(id) ?: return
        if (_states.value[id] is PortInstallState.Failed) return dataStore.clearPending(id)
        start(next.request, next.manifest, follows = true)
    }

    /** Nothing more is done by itself for the port: it is for the player to ask again. */
    private fun giveUp(id: String) {
        dataStore.clearPending(id)
        journal.of(id).filter { it.automatic }.forEach { journal.write(it.copy(automatic = false)) }
    }

    /** Whatever stopped the work without being foreseen: said on the page of the port, where it can be tried again. */
    private fun failed(id: String, error: Throwable) {
        android.util.Log.w(TAG, "$id: the work stopped", error)
        set(id, PortInstallState.Failed(errorOf(error)))
        runCatching { giveUp(id) }
    }

    /** Opens again the confirmation Android asked for the install under way. */
    fun reopenConfirmation(): Boolean = packages.reopenConfirmation()

    /** Tries again what failed. */
    fun retry(id: String) {
        clear(id)
        again[id]?.invoke()
    }

    /** Called when GamePort comes back to the front: the installs that stopped for want of the storage access start again by themselves once it is given. */
    fun retryAfterStorageAccess() {
        if (!hasAllFilesAccess() || stoppedForAccess(_states.value).isEmpty()) return
        scope.launch {
            // The system gives the process its new view of the storage a moment after the answer.
            delay(STORAGE_VIEW_DELAY_MS)
            stoppedForAccess(_states.value).forEach(::retry)
        }
    }

    fun cancel(id: String) {
        synchronized(queued) { queued.remove(id) }
        dataStore.clearPending(id)
        if (!jobs.isActive(id)) return
        cancelled += id
        jobs.stop(id)
    }

    /** The ports whose work the player stopped, until it has ended. */
    private val cancelled = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun stopped(id: String) {
        clear(id)
        if (cancelled.remove(id)) runCatching { giveUp(id) }
    }

    /** Goes on with the work that was left half done, the one GamePort was closed on: a download, or files that were being placed. */
    fun resumePending() {
        if (gate.updating.value) return
        scope.launch {
            runCatching {
                val manifests = catalog.load().all.associateBy { it.id }
                val idle = manifests.values.filter { isInstalled(it) && !jobs.isActive(it.id) }
                idle.forEach(::adoptCut)
                // Files an earlier GamePort put where the port does not read them.
                val toMove = idle.filter { misplaced(it).isNotEmpty() }.map { PortDataStore.Pending(it.id, null, emptySet(), filesOnly = true) }
                val pending = dataStore.pending()
                val placing = journal.all().filter { it.automatic && pending.none { request -> request.portId == it.portId } }.groupBy { it.portId }
                    .map { (id, left) -> PortDataStore.Pending(id, null, left.filterNot { it.manual }.map { it.sourceId }.toSet(), filesOnly = true) }
                (pending + placing + toMove.filter { move -> (pending + placing).none { it.portId == move.portId } }).forEach { request ->
                    val manifest = manifests[request.portId] ?: return@forEach giveUp(request.portId)
                    start(request, manifest, follows = false)
                }
            }.onFailure { android.util.Log.w(TAG, "the work left half done could not be gone on with", it) }
        }
    }

    /** The player left GamePort: what is being done stops, and goes on when it is opened again. */
    fun stopForExit() {
        synchronized(queued) { queued.clear() }
        jobs.stopAll()
    }

    fun dismiss(id: String) = clear(id)

    suspend fun uninstall(manifest: PortManifest): PackageGateway.Outcome =
        manifest.apk.packageName?.let { packages.uninstall(it) } ?: PackageGateway.Outcome.Failure("no package name")

    private fun clear(id: String) {
        _plans.update { it - id }
        _states.update { it - id }
        _requested.update { it - id }
    }

    private fun set(id: String, state: PortInstallState) {
        if (state !is PortInstallState.Failed) plan(id) { it.copy(last = state) }
        _states.update { it + (id to state) }
    }

    /** Changes the parts of the install of [id], when it has some. */
    private fun plan(id: String, change: (PortPlan) -> PortPlan) = _plans.update { plans -> plans[id]?.let { plans + (id to change(it)) } ?: plans }

    private fun PortManifest.steamSources(ids: Set<String>): List<DataSource> = data?.sources.orEmpty().filter { it.type == "steam" && it.id in ids }

    private suspend fun run(manifest: PortManifest, platformId: String?, chosen: Set<String>, filesOnly: Boolean, refresh: Boolean) {
        val id = manifest.id
        val pkg = manifest.apk.packageName
        val signer = manifest.apk.signerSha256
        if (!ManifestValidator.isInstallable(manifest) || pkg == null || signer == null) return set(id, PortInstallState.Failed(PortError.NOT_INSTALLABLE))
        val needsApp = !filesOnly && (!isInstalled(manifest) || refresh)
        _plans.update { it + (id to PortPlan(app = needsApp)) }
        finishPlacements(manifest)?.let { return set(id, PortInstallState.Failed(it)) }
        moveMisplaced(manifest)
        adoptCut(manifest)
        // Listed once what was left half done is in place: a game finished that way has nothing left to fetch.
        val expected = manifest.steamSources(if (refresh) chosen else chosen - gamesPresent(manifest))
        plan(id) { current -> expected.fold(current) { plan, source -> plan.with(source.id, source.label) } }
        if (needsApp) set(id, PortInstallState.Resolving)
        // Looked up before the games are downloaded, for the room its app takes to be counted with theirs.
        val looked = if (needsApp) lookUpApp(manifest, platformId) else null
        // Nothing to install: said before gigabytes of game are downloaded.
        if (looked == ReleaseLookup.None) return set(id, PortInstallState.Failed(PortError.NO_RELEASE))
        val known = (looked as? ReleaseLookup.Found)?.asset
        // The files the port plays come first: a port whose game is not found is not installed, as it could not start. They are downloaded
        // to the downloads of GamePort, and put where the port reads them once it is installed.
        // An update repairs the games of Steam that were not all placed too, whether or not they have something newer.
        val broken = journal.of(id).filter { !it.manual && (refresh || it.automatic) }.map { it.sourceId }
        val got = downloadData(manifest, chosen + broken, refresh, known?.let(::roomForApp) ?: 0L) ?: run {
            // Steam would not give the game (not in the library, not signed in, no connection): files the player put in the drop folder are looked for.
            val failed = (_states.value[id] as? PortInstallState.Failed)?.error
            if (failed !in STEAM_FAILURES) return
            val said = _states.value[id] as PortInstallState.Failed
            val problem = fromDropFolder(manifest, chosen)
            if (problem != null) {
                // A game that is there but does not fit is said as such; for the rest, what Steam answered says more.
                set(id, if (problem == PortError.NOT_ENOUGH_SPACE) PortInstallState.Failed(problem) else said)
                return
            }
            // They are in place already: nothing of them is left to download nor to move.
            plan(id) { current -> current.games.fold(current) { plan, game -> plan.done(game.sourceId) } }
            set(id, PortInstallState.Resolving)
            Downloaded(emptyList())
        }
        // Already installed: only its files are left to do.
        if (!needsApp) return placeData(manifest, got, chosen)
        set(id, PortInstallState.Resolving)
        val asset = known ?: when (val again = lookUpApp(manifest, platformId)) {
            is ReleaseLookup.Found -> again.asset
            ReleaseLookup.None -> return set(id, PortInstallState.Failed(PortError.NO_RELEASE))
            ReleaseLookup.Limited -> return set(id, PortInstallState.Failed(PortError.TOO_MANY_REQUESTS))
            ReleaseLookup.Offline -> return set(id, PortInstallState.Failed(PortError.OFFLINE))
        }

        val folder = (OwnedFolders.child(File(context.cacheDir, "ports"), id) ?: throw IOException("no folder of its own for the app of $id")).apply { mkdirs() }
        if (roomForApp(asset) + SPACE_MARGIN > folder.usableSpace) return set(id, PortInstallState.Failed(PortError.NOT_ENOUGH_SPACE))
        val apk = File(folder, asset.name)
        set(id, PortInstallState.Downloading(0f, 0L, asset.isPreRelease))
        val sha = try {
            download(id, asset, apk)
        } catch (e: IOException) {
            return set(id, PortInstallState.Failed(if (errorOf(e) == PortError.NOT_ENOUGH_SPACE) PortError.NOT_ENOUGH_SPACE else PortError.DOWNLOAD))
        }

        set(id, PortInstallState.Checking)
        val problem = ApkCheck.problem(pkg, signer, packages.packageNameOf(apk), packages.signersOf(apk), asset.sha256, sha)
        if (problem != null) {
            return set(id, PortInstallState.Failed(when (problem) {
                ApkProblem.UNREADABLE -> PortError.UNREADABLE
                ApkProblem.CORRUPT -> PortError.CORRUPT
                ApkProblem.WRONG_PACKAGE -> PortError.WRONG_PACKAGE
                ApkProblem.WRONG_SIGNER -> PortError.WRONG_SIGNER
            }))
        }

        set(id, PortInstallState.Installing())
        val onStep = { step: InstallStep, progress: Float -> set(id, PortInstallState.Installing(step, progress)) }
        when (val outcome = packages.install(listOf(apk), confirmTimeoutMs = CONFIRM_MS, onStep = onStep)) {
            PackageGateway.Outcome.Success -> {
                plan(id) { it.copy(appDone = true) }
                dataStore.setApkInstalled(id, releaseKey(asset))
                dataStore.setApkLatest(id, releaseKey(asset), asset.tag)
                dataStore.setPreRelease(id, asset.isPreRelease)
                placeData(manifest, got, chosen)
            }
            PackageGateway.Outcome.Cancelled -> set(id, PortInstallState.Failed(PortError.NOT_CONFIRMED))
            is PackageGateway.Outcome.Conflict -> set(id, PortInstallState.Failed(PortError.INSTALL_REFUSED)).also { android.util.Log.w(TAG, "install refused for a conflict: ${outcome.reason}") }
            is PackageGateway.Outcome.Failure -> set(id, PortInstallState.Failed(PortError.INSTALL_REFUSED)).also { android.util.Log.w(TAG, "install refused: ${outcome.reason}") }
        }
    }

    /**
     * Goes on with the files of the port that were being placed when GamePort was stopped. Null when there is nothing left of them, or when they have to be downloaded again;
     * otherwise what is wrong.
     */
    private suspend fun finishPlacements(manifest: PortManifest): PortError? {
        val left = journal.of(manifest.id).filter { it.resumable }
        if (left.isEmpty()) return null
        val destination = manifest.data?.let { PortDestination.resolve(it.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory()) } ?: return null
        if (destination.needsAllFilesAccess && !hasAllFilesAccess()) return PortError.NEEDS_STORAGE_ACCESS
        val work = currentCoroutineContext()
        var error: PortError? = null
        for (placement in left) {
            // Written down by an earlier GamePort, or for a port that has moved since: nothing is taken from a folder that is not one of these.
            if (!OwnedFolders.mayTake(placement, destination.folder, stagedRoots())) {
                android.util.Log.w(TAG, "${manifest.id}: ${placement.from} is not a folder to take files from")
                if (placement.moved) journal.forget(placement.portId, placement.sourceId) else journal.write(placement.copy(resumable = false))
                continue
            }
            set(manifest.id, if (placement.manual) PortInstallState.CopyingData(0f) else PortInstallState.PlacingData)
            val done = placer.resume(placement, destination.folder, check = { work.ensureActive() }, onBytes = copyProgress(placement))
            if (done) {
                if (!placement.manual && !placement.moved) removeStaged(placement.portId, placement.sourceId, File(placement.from))
                continue
            }
            // Files that only changed place, and that are in neither: nothing says there is more to do than what the page of the port shows.
            if (placement.moved) {
                journal.forget(placement.portId, placement.sourceId)
                continue
            }
            journal.write(placement.copy(resumable = false))
            // The player's copy is no longer there: only they can bring it again.
            if (placement.manual) error = PortError.MANUAL_NOT_FOUND
        }
        return error
    }

    private fun misplaced(manifest: PortManifest): List<Pair<DataSource, List<FilePlacement.Item>>> {
        val data = manifest.data ?: return emptyList()
        if (data.sources.none { source -> source.rename.any { it.value.isEmpty() } }) return emptyList()
        val folder = PortDestination.resolve(data.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory())?.folder ?: return emptyList()
        return data.sources.filter { !journal.isUnfinished(manifest.id, it.id) }.map { it to FilePlacement.misplaced(folder, it, data.verify) }.filter { it.second.isNotEmpty() }
    }

    /** Puts where the port reads them the files that an earlier GamePort left in a folder it does not read. They only change name: nothing is downloaded nor copied. */
    private suspend fun moveMisplaced(manifest: PortManifest) {
        val found = misplaced(manifest)
        if (found.isEmpty()) return
        val folder = PortDestination.resolve(manifest.data?.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory())?.folder ?: return
        if (!hasAllFilesAccess()) return
        set(manifest.id, PortInstallState.PlacingData)
        val work = currentCoroutineContext()
        for ((source, items) in found) {
            android.util.Log.i(TAG, "${manifest.id}: ${items.size} file(s) of ${source.id} were where the port does not read them, they are moved")
            val placement = Placement(manifest.id, source.id, folder.path, manual = false, items.map { PlannedFile(it.source, it.path, it.size) }, moved = true)
            placer.begin(placement)
            placer.carryOut(placement, folder, check = { work.ensureActive() })
        }
    }

    /** Tells how far a copy of the player's files has got, a hundred times at most. */
    private fun copyProgress(placement: Placement): (Long) -> Unit {
        if (!placement.manual) return {}
        val total = placement.files.sumOf { it.size }.coerceAtLeast(1L)
        var shown = 0
        return { bytes ->
            val percent = (bytes * 100 / total).toInt().coerceIn(0, 99)
            if (percent != shown) {
                shown = percent
                set(placement.portId, PortInstallState.CopyingData(percent / 100f))
            }
        }
    }

    /** What is kept about files that are all in place. */
    private fun recordPlaced(placement: Placement, folder: File, files: List<Pair<String, Long>>) {
        val (id, source) = placement.portId to placement.sourceId
        // Whether the game was whole is not known from its files changing place: only what was recorded follows them.
        if (placement.moved && source !in dataStore.fetched(id)) return
        // An update brings only what changed: the files that were there and still are stay in the record.
        val names = files.map { it.first }.toSet()
        val before = dataStore.placed(id, source).orEmpty().filter { (path, size) -> path !in names && File(folder, path).let { it.isFile && it.length() == size } }
        dataStore.recordPlaced(id, source, before + files)
        if (!placement.moved) dataStore.setOrigin(id, source, if (placement.manual) "manual" else "steam")
        if (placement.depots.isNotEmpty()) {
            // What it was fetched from, to tell later when Steam has a newer build of it.
            dataStore.setDepotsInstalled(id, source, dataStore.depotsInstalled(id, source) + placement.depots)
            dataStore.setDepotsLatest(id, source, dataStore.depotsLatest(id, source) + placement.depots)
        }
        dataStore.setStaging(id, source, false)
        dataStore.markFetched(id, source)
    }

    /**
     * Puts the game in the files the player brought where the port reads it: looks for it in the folder they chose, checks that it is all there
     * (against Steam's list of its files when that can be read, else by its key files), then copies it. The player's files are only read. A game that is where the port reads
     * it already is only written down. Returns what is wrong, or null when done.
     */
    private suspend fun importManual(manifest: PortManifest, source: DataSource, folder: File): PortError? {
        val destination = manifest.data?.let { PortDestination.resolve(it.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory()) } ?: return PortError.NO_FILES
        if (destination.needsAllFilesAccess && !hasAllFilesAccess()) return PortError.NEEDS_STORAGE_ACCESS
        val work = currentCoroutineContext()
        moveMisplaced(manifest)
        val listed = expectedFiles(source)
        val error = ManualImport(journal, placer).run(
            manifest.id, source, folder, destination.folder, listed, SPACE_MARGIN, demos = manifest.data?.verify.orEmpty(), check = { work.ensureActive() }, onBytes = ::copyProgress,
        )
        if (error == null) android.util.Log.i(TAG, "${source.id}: the player's copy in ${folder.path} is where the port reads it") else android.util.Log.w(TAG, "${source.id}: the copy in ${folder.path} was not taken ($error)")
        return error
    }

    /** The files Steam lists for a game, to compare a copy of the player's with, when they can be read (the catalog names the depots, and the account may not need to own the game). */
    private suspend fun expectedFiles(source: DataSource): Map<String, Set<Long>>? {
        val appId = source.appId ?: return null
        if (source.depots.isEmpty()) return null
        runCatching { auth.restoreSession() }
        val session = sessions.current.value ?: return null
        return kotlinx.coroutines.withTimeoutOrNull(EXPECTED_MS) {
            runCatching {
                val branch = source.branch ?: "public"
                val wanted = DepotChoice.hinted(SteamAppFiles.depots(session, appId, branch), source.depots, null) ?: return@runCatching null
                val listed = SteamAppFiles.listings(session, appId, wanted, branch).values.map { (it as? DepotListing.Files)?.files }
                if (listed.any { it == null }) null
                else listed.filterNotNull().flatten().filter { it.size > 0 }.let { files ->
                    val game = GameLayout.of(files.map { it.path }, source) ?: return@runCatching null
                    files.mapNotNull { file -> GameLayout.inGame(file.path, game)?.let { it to file.size } }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
                }
            }.getOrNull()
        }
    }

    /** The games of [chosen] that are not on the device and that the drop folder holds: copied in. Null when every one of them is there after, else what is wrong. */
    private suspend fun fromDropFolder(manifest: PortManifest, chosen: Set<String>): PortError? {
        val data = manifest.data ?: return PortError.MANUAL_NOT_FOUND
        val present = gamesPresent(manifest)
        val missing = data.sources.filter { it.type == "steam" && it.id in chosen && it.id !in present }
        if (missing.isEmpty()) return PortError.MANUAL_NOT_FOUND
        val folder = dropFolder(manifest).also { it.mkdirs() }
        return missing.firstNotNullOfOrNull { importManual(manifest, it, folder) }
    }

    /**
     * Imports the game [sourceId] from a folder the player chose: where they put the files of a game that does not come from Steam. One job at a
     * time for the port, like an install; the state says what is wrong, if anything.
     */
    fun importFolder(manifest: PortManifest, sourceId: String, folder: File?) {
        val source = manifest.data?.sources?.firstOrNull { it.id == sourceId } ?: return
        val id = manifest.id
        synchronized(queued) {
            if (jobs.isActive(id)) return
            again[id] = { importFolder(manifest, sourceId, folder) }
            if (gate.updating.value) return set(id, PortInstallState.Failed(PortError.APP_UPDATING))
            jobs.start(id, then = { followUp(id) }) {
                _requested.update { it + (id to setOf(sourceId)) }
                _plans.update { it + (id to PortPlan(app = false, copying = sourceId).with(sourceId, source.label)) }
                set(id, PortInstallState.CopyingData(0f))
                val error = importManual(manifest, source, folder ?: dropFolder(manifest).also { it.mkdirs() })
                if (error != null) set(id, PortInstallState.Failed(error)).also { giveUp(id) } else clear(id)
            }
        }
    }

    /** A game downloaded, waiting in the downloads of GamePort to be put where the port reads it. */
    private class Staged(val source: DataSource, val folder: File, val depots: Map<Int, Long>)

    /** The games that were downloaded, and the one that did not come while what was asked for goes on without it. */
    private class Downloaded(val staged: List<Staged>, val aside: DownloadPlan.Aside? = null)

    /**
     * Downloads the Steam games of [chosen] that are not on the device yet to the downloads of GamePort. Returns what was downloaded (nothing when
     * there is nothing to do), or null when it failed: the reason is then the state of the port.
     */
    private suspend fun downloadData(manifest: PortManifest, chosen: Set<String>, refresh: Boolean, roomForApp: Long): Downloaded? {
        val id = manifest.id
        val data = manifest.data
        val present = gamesPresent(manifest)
        val sources = data?.sources.orEmpty().filter { it.type == "steam" && it.id in chosen }
        if (data == null || sources.isEmpty()) return Downloaded(emptyList())
        val storage = Environment.getExternalStorageDirectory()
        val destination = PortDestination.resolve(data.destination, manifest.apk.packageName, storage) ?: return Downloaded(emptyList())
        // The voices of the player's language are a depot of their own: they come with the game, and are added to a game placed without them.
        val locale = Locale.getDefault().language
        val steamLanguage = SteamLanguage.chosen(settings.gameLanguage.value, locale)
        val todo = sources.filter { refresh || it.id !in present || (steamLanguage != null && dataStore.depotsInstalled(id, it.id).isNotEmpty()) }
        if (todo.isEmpty()) return Downloaded(emptyList())
        if (destination.needsAllFilesAccess && !hasAllFilesAccess()) return fail(id, PortError.NEEDS_STORAGE_ACCESS)
        // The connection to Steam is closed when nothing needs it: this asks for it again.
        runCatching { auth.restoreSession() }
        val session = sessions.current.value ?: return fail(id, PortError.NOT_SIGNED_IN)
        val staged = mutableListOf<Staged>()
        val fullCount = todo.count { refresh || it.id !in present }.coerceAtLeast(1)
        var fullDone = 0
        // The game asked for first, then what it needs.
        val primary = manifest.primaryGame(chosen)?.sourceId
        val waiting = ArrayDeque(todo.sortedBy { if (it.id == primary) 0 else 1 })
        val taken = mutableSetOf<String>()
        // The games taken because the one asked for lacks what they have: they are not asked for themselves.
        val added = mutableSetOf<String>()
        var stopped: PortInstallState.Failed? = null
        fun stop(error: PortError, game: Localized? = null): List<Staged>? {
            stopped = PortInstallState.Failed(error, game)
            return null
        }
        /** The game [source], downloaded: nothing when there is nothing to do, null when it failed ([stopped] says why). */
        suspend fun fetch(source: DataSource): List<Staged>? {
            val full = refresh || source.id !in present
            val recorded = dataStore.depotsInstalled(id, source.id)
            // The name shown is the game that was asked for, whatever else comes with it (the game it needs, the voices of the player's language).
            val label = (manifest.primaryGame(chosen)?.name ?: source.label).inLanguage(locale).ifEmpty { source.id }
            val index = minOf(fullDone + 1, fullCount)
            plan(id) { it.with(source.id, source.label) }
            val step = { progress: Float, speed: Long, checking: Boolean -> set(id, PortInstallState.FetchingData(label, index, fullCount, progress, speed, checking, source.id)) }
            step(0f, 0L, true)
            val branch = source.branch ?: "public"
            val appId = source.appId ?: return stop(PortError.NO_FILES)
            val depots = try {
                SteamAppFiles.depots(session, appId, branch, shared = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return stop(PortError.OFFLINE)
            }
            val (lent, own) = depots.filterNot { it.lowViolence }.partition { it.sharedFrom != null }
            val voices = steamLanguage?.let { l -> own.filter { it.language == l } }.orEmpty()
            val spoken = DepotChoice.language(own, steamLanguage)
            // Only the depots with a file the port reads: a game's files are split among several, and most are not needed. The catalog says
            // which when it knows; otherwise each depot is looked into (the other languages' depots not: only the player's has voices to take).
            val hinted = DepotChoice.hinted(depots, source.depots, spoken)
            val proofs = GameLayout.proofs(data, source)
            // Steam's lists of the files, read before the first byte: a game with nothing in it for the port is said at once, not after gigabytes.
            val listings = LinkedHashMap<SteamDepot, DepotListing>()
            suspend fun ask(about: Collection<SteamDepot>) {
                listings += SteamAppFiles.listings(session, appId, about.filter { it !in listings }, branch)
            }
            suspend fun refuse(reason: DownloadPlan.Reason) =
                stop(DownloadPlan.errorOf(reason, if (reason == DownloadPlan.Reason.NOTHING_FOR_PORT) null else ownership.owns(appId)), source.label)
            // Steam does not give these with the game: the one they belong to is taken too, when the port plays it.
            fun addOwnersOf(notLent: Collection<SteamDepot>) {
                val owners = notLent.mapNotNull { it.sharedFrom }
                val games = data.sources.filter { other -> other.type == "steam" && other.appId in owners && other.id !in present && other.id !in taken && waiting.none { it.id == other.id } }
                added += games.map { it.id }
                waiting += games
            }
            val discovered = full && hinted == null
            val looked: List<SteamDepot> = when {
                !full -> voices
                hinted != null -> hinted
                else -> {
                    val candidates = own.filter { it.language == null || it.language == spoken }
                    ask(candidates)
                    // What its own depots do not have can be in those another app lends it.
                    val ownFiles = candidates.associateWith { (listings[it] as? DepotListing.Files)?.files }
                    fun pathsOf(files: Map<SteamDepot, List<DepotFile>?>) = files.values.flatMap { it.orEmpty() }.filter { it.size > 0 }.map { it.path }
                    val here = pathsOf(ownFiles)
                    val lacking = GameLayout.of(here, source, proofs).orEmpty().let { game -> DepotChoice.lacking(source, here.mapNotNull { GameLayout.inGame(it, game) }, proofs) }
                    val lenders = if (lacking.isEmpty()) emptyList() else lent.filter { it.language == null || it.language == DepotChoice.language(lent, steamLanguage) }
                    ask(lenders)
                    val lentFiles = lenders.associateWith { (listings[it] as? DepotListing.Files)?.files }
                    val game = GameLayout.of(here + pathsOf(lentFiles), source, proofs).orEmpty()
                    candidates + lenders.filter { lentFiles[it] == null } + DepotChoice.holding(lentFiles, lacking, game)
                }
            }
            // A game already there only takes what is new or changed: a depot it was fetched from, in the same version, is not fetched again.
            // One whose files were not all placed takes everything: what was recorded no longer says what is there.
            // So does one whose files are not those that were recorded, while one that only lacks a depot (Episode Two without the folder of Episode One) takes that depot alone.
            val kept = recorded.isNotEmpty() && !journal.isUnfinished(id, source.id) && (refresh || (recordedFiles(id, source) != null && intact(destination.folder, id, source)))
            var wanted = if (!full || kept) looked.filter { recorded[it.id] != it.manifestId } else looked
            // Lent to several games of the port, a depot is taken once.
            val elsewhere = data.sources.filter { it.id != source.id && it.id in present && !refresh }.flatMap { dataStore.depotsInstalled(id, it.id).entries }.associate { it.key to it.value } + staged.flatMap { it.depots.entries }.associate { it.key to it.value }
            wanted = wanted.filter { it.sharedFrom == null || elsewhere[it.id] != it.manifestId }
            if (wanted.isEmpty()) return if (full && recorded.isEmpty()) stop(PortError.NO_FILES, source.label) else emptyList()
            ask(wanted)
            // For a game that is there, what it was fetched from has to be told about when it does not come, and the voices when they are all that is looked for.
            val awaited = if (!full) wanted.map { it.id }.toSet() else if (kept) recorded.keys else null
            val plan = when (val decision = DownloadPlan.decide(listings.filterKeys { it in looked }, wanted, source, proofs, awaited)) {
                is DownloadPlan.Take -> decision
                is DownloadPlan.Stop -> {
                    android.util.Log.w(TAG, "${source.id}: nothing is downloaded (${decision.reason}), depots ${listings.map { (depot, listing) -> "${depot.id} ${if (listing is DepotListing.Files) "read" else listing}" }}")
                    // Whatever an earlier try kept of it is of no use to the port either.
                    if (decision.proven) forgetDownloads(id, source.id)
                    return refuse(decision.reason)
                }
            }
            val passed = wanted.filter { it !in plan.depots && it !in plan.useless }
            if (passed.isNotEmpty()) android.util.Log.w(TAG, "${source.id}: Steam does not give the files of the depots ${passed.map { "${it.id} ${listings[it]}" }}")
            addOwnersOf(plan.notLent)
            // A depot with nothing for the port (voices it does not read) is written down as seen, not downloaded nor offered again. Those that were only looked into are not.
            val seen = plan.useless.filter { !discovered || it.language != null }
            if (plan.depots.isEmpty()) {
                if (seen.isNotEmpty()) dataStore.setDepotsInstalled(id, source.id, recorded + seen.associate { it.id to it.manifestId })
                return emptyList()
            }
            wanted = wanted.filter { it in plan.depots || it in plan.untold }
            if (full) fullDone++
            android.util.Log.i(TAG, "${source.id}: app $appId branch $branch, depots to download ${wanted.map { it.id }} of ${depots.map { it.id }}")
            val folder = stagedFolder(id, source.id).apply { mkdirs() }
            // By path: the same path can be in several depots, with one size in each.
            fun sizesOf(depots: Collection<SteamDepot>) = depots.flatMap { (listings[it] as? DepotListing.Files)?.files.orEmpty() }
                .filter { it.size > 0 && GameLayout.inGame(it.path, plan.game)?.let { path -> PathPattern.anyMatches(path, source.include) } == true }.groupBy({ it.path }, { it.size })
            val refused = mutableSetOf<SteamDepot>()
            // The largest file once more: moved from one storage to another, a file is there twice for a moment.
            val largest = sizesOf(wanted).values.maxOfOrNull { it.max() } ?: 0L
            val needed = (wanted.sumOf { it.installBytes } - DownloadMeter.bytesOnDisk(folder)).coerceAtLeast(0L) + largest + roomForApp
            if (needed + SPACE_MARGIN > folder.usableSpace) return stop(PortError.NOT_ENOUGH_SPACE)
            // From here on what is in the downloads is not what an earlier placement left there.
            dataStore.setStaging(id, source.id, true)
            journal.get(id, source.id)?.takeIf { it.resumable }?.let { journal.write(it.copy(resumable = false)) }
            // The same reading of a download as for the games: checking what is already there (with how far it has read), then downloading.
            val meter = DownloadMeter(DownloadMeter.bytesOnDisk(folder))
            step(meter.start.progress, meter.start.bytesPerSecond, meter.start.verifying)
            android.util.Log.i(TAG, "${source.id}: downloading to ${folder.path}")
            try {
                // One depot after the other, in order of their number: a game's files are split over depots, and the same path can be in two (an empty
                // one in the base, the real one in a patch). Downloaded together, the base can empty again what the patch wrote.
                val totalBytes = wanted.sumOf { it.downloadBytes }.coerceAtLeast(1L)
                var doneBytes = 0L
                var receivedBefore = 0L
                for (depot in orderDepots(wanted, listings)) {
                    var receivedNow = 0L
                    try {
                        downloader.download(appId, listOf(depot.id), folder, mapOf(depot.id to depot.downloadBytes), branch) { fraction, received ->
                            receivedNow = received
                            val overall = if (fraction < 0f) -1f else ((doneBytes + fraction * depot.downloadBytes) / totalBytes).toFloat().coerceIn(0f, 1f)
                            val reading = meter.update(overall, receivedBefore + received)
                            step(reading.progress, reading.bytesPerSecond, reading.verifying)
                        }
                    } catch (e: Exception) {
                        // Another app's depot can be listed and then refused: the rest of the game does not wait for it.
                        if (e is CancellationException || depot.sharedFrom == null || !isNotOwned(e)) throw e
                        refused += depot
                    }
                    // Or passed over without a word.
                    if (depot.sharedFrom != null && sizesOf(listOf(depot)).keys.let { paths -> paths.isNotEmpty() && paths.none { File(folder, it).isFile } }) refused += depot
                    doneBytes += depot.downloadBytes
                    receivedBefore += receivedNow
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "download of ${source.id} failed", e)
                // Steam refuses a game the account has no licence for: said as it is, not as a download that failed.
                val notOwned = isNotOwned(e)
                return stop(game = source.label.takeIf { notOwned }, error = when {
                    notOwned -> PortError.NOT_OWNED
                    errorOf(e) == PortError.NOT_ENOUGH_SPACE -> PortError.NOT_ENOUGH_SPACE
                    else -> PortError.DATA_FAILED
                })
            }
            if (refused.isNotEmpty()) {
                android.util.Log.w(TAG, "${source.id}: Steam does not give the depots ${refused.map { it.id }} with it")
                wanted = wanted - refused
                addOwnersOf(refused)
                if (wanted.isEmpty()) return emptyList()
            }
            // What the downloader says is done is checked against the manifest: a file missing or of another size means the download is not
            // finished (a placeholder is created before its content), and nothing incomplete is ever put where the port reads it.
            // A list that could not be read before may be now. A depot with none is not written down as fetched.
            val untold = plan.untold.filter { it in wanted }
            if (untold.isNotEmpty()) {
                untold.forEach(listings::remove)
                ask(untold)
            }
            val bad = sizesOf(wanted).filter { (path, accepted) ->
                // Folders are in the manifest too, with no size: only files are looked at.
                val file = File(folder, path)
                !file.isFile || file.length() !in accepted
            }.map { (path, accepted) -> DepotFile(path, accepted.first()) }
            if (bad.isNotEmpty()) {
                android.util.Log.w(TAG, "${source.id}: ${bad.size} file(s) incomplete after the download, e.g. ${bad.first().path} (${File(folder, bad.first().path).length()} bytes, expected ${bad.first().size})")
                bad.forEach { FilePlacement.targetOf(folder, it.path)?.delete() }
                OwnedFolders.removeChild(folder, ".DepotDownloader")
                return stop(PortError.DATA_FAILED)
            }
            android.util.Log.i(TAG, "${source.id}: downloaded and checked")
            return listOf(Staged(source, folder, (wanted.filter { listings[it] is DepotListing.Files } + seen).associate { it.id to it.manifestId }))
        }
        var aside: DownloadPlan.Aside? = null
        while (waiting.isNotEmpty()) {
            val source = waiting.removeFirst()
            if (!taken.add(source.id)) continue
            val got = fetch(source)
            if (got != null) {
                plan(id) { it.done(source.id) }
                staged += got
                continue
            }
            val failed = stopped ?: PortInstallState.Failed(PortError.UNEXPECTED)
            val voices = !refresh && source.id in present
            // What was asked for, already downloaded, does not wait for a game that only completes it, nor for voices.
            if (source.id !in added && !voices) return null.also { set(id, failed) }
            plan(id) { it.missing(source.id) }
            android.util.Log.w(TAG, "${source.id}: did not come (${failed.error}), the rest goes on without it")
            if (aside == null || aside.voices) aside = DownloadPlan.Aside(failed, voices)
        }
        return Downloaded(staged, aside)
    }

    /**
     * The order the depots are downloaded in: by number, except that a depot never comes after another that would be emptied by it. A depot can
     * list a file with no content (a placeholder) that another lists with its content: written last, the placeholder would empty the real file.
     */
    private fun orderDepots(depots: List<SteamDepot>, listings: Map<SteamDepot, DepotListing>): List<SteamDepot> {
        val byId = depots.sortedBy { it.id }
        if (byId.size < 2) return byId
        val listed = byId.associate { it.id to (listings[it] as? DepotListing.Files)?.files.orEmpty() }
        // The paths each depot lists empty, and those it lists with content.
        val empty = byId.associate { depot -> depot.id to listed.getValue(depot.id).filter { it.size == 0L }.map { it.path }.toSet() }
        val full = byId.associate { depot -> depot.id to listed.getValue(depot.id).filter { it.size > 0L }.map { it.path }.toSet() }
        val ordered = byId.toMutableList()
        // A depot with a placeholder goes before the depots that hold the real file.
        repeat(ordered.size) {
            for (placeholder in ordered.toList()) for (real in ordered.toList()) {
                if (placeholder.id == real.id || empty.getValue(placeholder.id).none { it in full.getValue(real.id) }) continue
                if (ordered.indexOf(placeholder) > ordered.indexOf(real)) {
                    ordered.remove(placeholder)
                    ordered.add(ordered.indexOf(real), placeholder)
                }
            }
        }
        return ordered
    }

    private fun isNotOwned(e: Exception) = e.message.orEmpty().contains("not available from this account")

    private fun fail(id: String, error: PortError): Downloaded? {
        set(id, PortInstallState.Failed(error))
        return null
    }

    /** Puts what was downloaded where the port reads it, and forgets the downloads. */
    private suspend fun placeData(manifest: PortManifest, downloaded: Downloaded, chosen: Set<String>) {
        val staged = downloaded.staged
        val id = manifest.id
        val data = manifest.data
        val destination = data?.let { PortDestination.resolve(it.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory()) }
        if (staged.isEmpty() || destination == null) return finish(manifest, chosen, downloaded.aside)
        set(id, PortInstallState.PlacingData)
        val work = currentCoroutineContext()
        val placements = staged.map { item ->
            val game = GameLayout.rootIn(item.folder, item.source, GameLayout.proofs(data, item.source))
            val files = FilePlacement.plan(game, destination.folder, item.source.include, item.source.rename)
            if (files.isEmpty()) {
                // The downloads stay: what is wrong is where the files are looked for, and the next try does not download gigabytes again to find the same.
                android.util.Log.w(TAG, "$id: nothing of ${item.source.id} is for the port, its downloads are kept")
                return set(id, PortInstallState.Failed(PortError.NO_FILES, item.source.label))
            }
            Placement(id, item.source.id, game.path, manual = false, files.map { PlannedFile(it.source, it.path, it.size) }, item.depots)
        }
        // All written down before the first file is moved: whatever happens from here on, GamePort goes on with them.
        if (placements.any { !OwnedFolders.mayTake(it, destination.folder, stagedRoots()) }) throw IOException("the downloads of $id are not in a folder of its own")
        placements.forEach(placer::begin)
        for (placement in placements) {
            placer.carryOut(placement, destination.folder, check = { work.ensureActive() })
            removeStaged(id, placement.sourceId, File(placement.from))
        }
        finish(manifest, chosen, downloaded.aside)
    }

    /** Ends the work: done, unless a game that was asked for lacks a file the port needs, which is said with where it can come from (see [DownloadPlan.outcome]). */
    private fun finish(manifest: PortManifest, chosen: Set<String>, aside: DownloadPlan.Aside?) {
        val data = manifest.data
        val folder = data?.let { PortDestination.resolve(it.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory()) }?.folder
        val lacking = data?.sources.orEmpty().filter { folder != null && it.type == "steam" && it.id in chosen }.firstNotNullOfOrNull { source ->
            UserFiles.lacking(data!!, source, folder!!, chosen)?.let { PortInstallState.Failed(PortError.GAME_INCOMPLETE, source.label, it.file, it.alsoIn?.label) }
        }
        val said = DownloadPlan.outcome(lacking, aside) ?: return clear(manifest.id)
        android.util.Log.w(TAG, "${manifest.id}: ended with ${said.error} ${said.file.orEmpty()}")
        set(manifest.id, said)
    }

    /**
     * Looks for the app of [manifest] for this device: in the latest release of the project, and only if it is not there in the list of its releases (one that has only
     * pre-releases has no latest one, and one with several games can have another as its latest).
     */
    suspend fun lookUpApp(manifest: PortManifest, platformId: String?): ReleaseLookup {
        val repo = manifest.apk.source.repo
        return ReleaseFinder(::fetch).find(repo, manifest.apk.assetPatternFor(platformId), dataStore.needsReleaseList(repo)) { dataStore.setNeedsReleaseList(repo, it) }
    }

    /**
     * The size of the app of the port as its latest release has it, for its page; null when GitHub does not say. A device without an account is given few requests an hour
     * and an install needs them: looking at pages only uses what is left above [REQUESTS_KEPT].
     */
    suspend fun appSize(manifest: PortManifest, platformId: String?): Long? {
        val key = manifest.apk.source.repo + " " + manifest.apk.assetPatternFor(platformId)
        appSizes[key]?.let { return it }
        if (requestsLeft < REQUESTS_KEPT && System.currentTimeMillis() < requestsBackAt) return null
        val found = lookUpApp(manifest, platformId) as? ReleaseLookup.Found ?: return null
        return found.asset.size.takeIf { it > 0 }?.also { appSizes[key] = it }
    }

    private val appSizes = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** What GitHub said of the requests it still grants, and when it grants them all again. */
    @Volatile private var requestsLeft = Int.MAX_VALUE
    @Volatile private var requestsBackAt = 0L

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json").header("User-Agent", "GamePort").build()
        client.newCall(request).execute().use { response ->
            response.header("X-RateLimit-Remaining")?.toIntOrNull()?.let { requestsLeft = it }
            response.header("X-RateLimit-Reset")?.toLongOrNull()?.let { requestsBackAt = it * 1000 }
            if (!response.isSuccessful) throw HttpError(response.code)
            response.body?.string() ?: throw IOException("empty answer")
        }
    }

    /** Downloads [asset] to [target] and returns its SHA-256. */
    private suspend fun download(id: String, asset: ReleaseAsset, target: File): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(asset.url).header("User-Agent", "GamePort").build()
        val digest = MessageDigest.getInstance("SHA-256")
        val speed = SpeedMeter()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("empty answer")
            val total = body.contentLength().takeIf { it > 0 } ?: asset.size
            var received = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastTell = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        received += read
                        val now = System.currentTimeMillis()
                        if (now - lastTell >= 500) {
                            lastTell = now
                            set(id, PortInstallState.Downloading(if (total > 0) (received.toFloat() / total).coerceIn(0f, 0.99f) else 0f, speed.update(received), asset.isPreRelease))
                        }
                        if (!isActive) throw CancellationException()
                    }
                }
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        /**
         * Whether [staged] is what a placement in [folder] left when it was cut off. Each file left it once it was placed, one after the other, so none that is still there is in
         * [folder] too, but for the one being copied. Otherwise the downloads are those of another try, and the game in [folder] came by other means: it is left alone.
         */
        internal fun cutByEarlier(verified: Boolean, fetched: Boolean, staging: Boolean, staged: File, folder: File, source: DataSource): Boolean {
            if (!verified || fetched || staging || !staged.isDirectory) return false
            val left = FilePlacement.plan(staged, folder, source.include, source.rename)
            val both = left.filter { File(folder, it.path).exists() }
            return left.isNotEmpty() && (both.isEmpty() || (both.size == 1 && FilePlacement.isBeginningOf(File(folder, both[0].path), File(staged, both[0].source))))
        }

        /** How long the confirmation of an install is waited for: meanwhile the other installs, and GamePort's own update, wait too. */
        private const val CONFIRM_MS = 5 * 60_000L

        private const val STORAGE_VIEW_DELAY_MS = 1_000L

        internal fun stoppedForAccess(states: Map<String, PortInstallState>): List<String> =
            states.filterValues { (it as? PortInstallState.Failed)?.error == PortError.NEEDS_STORAGE_ACCESS }.keys.toList()

        /** The room an app takes to be installed: its file, the copy handed to the system, and the app itself. */
        private const val REQUESTS_KEPT = 30

        internal fun roomForApp(asset: ReleaseAsset): Long = asset.size * 3

        /** What to tell the player of an error nothing foresaw. */
        internal fun errorOf(error: Throwable): PortError = if (generateSequence(error) { it.cause }.take(8).any { it is NoRoomException || it.message.orEmpty().let { text -> "ENOSPC" in text || "No space left" in text } }) PortError.NOT_ENOUGH_SPACE else PortError.UNEXPECTED

        /** What tells one release file from another: its SHA-256 when GitHub gives it, else its tag and size. */
        fun releaseKey(asset: ReleaseAsset): String = asset.sha256 ?: "${asset.tag}:${asset.size}"

        const val TAG = "GPPorts"
        const val SPACE_MARGIN = 256L * 1024 * 1024
        const val EXPECTED_MS = 30_000L

        /** The most GitHub gives in one answer. */

        /** What Steam can fail with that the files of the player can stand in for. */
        private val STEAM_FAILURES = setOf(PortError.NOT_OWNED, PortError.NOT_SIGNED_IN, PortError.OFFLINE, PortError.DOWNLOAD, PortError.DATA_FAILED, PortError.NO_FILES)
    }
}
