package app.gameport.core.ports

import android.content.Context
import android.content.Intent
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.ManifestValidator
import app.gameport.core.catalog.PathPattern
import app.gameport.core.catalog.primaryGame
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.inLanguage
import app.gameport.core.catalog.assetPatternFor
import app.gameport.core.install.DownloadMeter
import app.gameport.core.install.ForegroundWork
import app.gameport.core.install.PackageGateway
import app.gameport.core.install.SpeedMeter
import app.gameport.core.steam.GameDownloader
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.DepotFile
import app.gameport.core.steam.session.SteamAppFiles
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    data class Downloading(val progress: Float, val bytesPerSecond: Long) : PortInstallState

    /** The APK is downloaded and being checked against what the catalog says it must be. */
    data object Checking : PortInstallState

    /** Handed to Android, which may ask the player to confirm. */
    data object Installing : PortInstallState

    /** A game of Steam is being downloaded for the port: [source] of [total], counting from 1. [checking] while the files already there are looked at. */
    data class FetchingData(val source: String, val index: Int, val total: Int, val progress: Float, val bytesPerSecond: Long, val checking: Boolean) : PortInstallState

    /** The downloaded files are being put where the port reads them. */
    data object PlacingData : PortInstallState

    data class Failed(val error: PortError) : PortInstallState
}

enum class PortError {
    NOT_INSTALLABLE, OFFLINE, NO_RELEASE, DOWNLOAD, UNREADABLE, CORRUPT, WRONG_PACKAGE, WRONG_SIGNER, INSTALL_REFUSED,

    /** The files come from Steam and there is no account signed in. */
    NOT_SIGNED_IN,

    /** The folder the port reads is out of reach until the access to all files is allowed. */
    NEEDS_STORAGE_ACCESS,

    /** Steam would not give the files of a game: the account does not own it. */
    NOT_OWNED,

    /** The game has none of the files the port reads on that branch. */
    NO_FILES,
    NOT_ENOUGH_SPACE,
    DATA_FAILED,

    /** The folder the player chose holds none of the files the port reads for that game. */
    MANUAL_NOT_FOUND,

    /** The folder holds the game, but not all of it. */
    MANUAL_INCOMPLETE,
}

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
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()
    private val _states = MutableStateFlow<Map<String, PortInstallState>>(emptyMap())
    private val client = OkHttpClient.Builder().followRedirects(true).build()

    /** The installs in progress, or failed, by port id. A port that is not there is not being installed. */
    val states: StateFlow<Map<String, PortInstallState>> = _states.asStateFlow()

    private val _requested = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    /** The sources (games) each install in progress was asked for, so a page can say which game it is about, not only which port. */
    val requested: StateFlow<Map<String, Set<String>>> = _requested.asStateFlow()

    /** The version the installed port says it is, or null when it is not installed. */
    fun installedVersion(manifest: PortManifest): String? = manifest.apk.packageName?.let(packages::versionNameOf)

    /** Where the player can put the files of a game that do not come from Steam, for GamePort to find them and put them where the port reads them. */
    fun dropFolder(manifest: PortManifest): File = File(Environment.getExternalStorageDirectory(), "Download/GamePort/${manifest.id}").also { it.mkdirs() }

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
        val checked = data.verify.isNotEmpty() && data.verify.all { File(destination.folder, it.path).exists() }
        return steam.filter { (it.id in fetched && intact(destination.folder, manifest.id, it)) || (steam.size == 1 && checked) }.map { it.id }.toSet()
    }

    /**
     * Whether what GamePort put there for [source] is still there, whole: each file it recorded, as far as a look at some of them tells (the
     * biggest ones and a spread through the others, as a game has thousands). A game placed before sizes were recorded is looked at as before.
     */
    private fun intact(folder: File, portId: String, source: app.gameport.core.catalog.DataSource): Boolean {
        val placed = dataStore.placed(portId, source.id) ?: return FilePlacement.isPresent(folder, source.include, source.rename)
        val sample = placed.sortedByDescending { it.second }.take(8) + placed.filterIndexed { index, _ -> index % maxOf(1, placed.size / 24) == 0 }
        return sample.all { (path, size) -> File(folder, path).let { it.isFile && it.length() == size } }
    }

    /** The sources of Steam of [manifest] whose files are not yet where the port reads them. */
    fun missingSteamSources(manifest: PortManifest): List<String> =
        gamesPresent(manifest).let { present -> manifest.data?.sources.orEmpty().filter { it.type == "steam" }.map { it.id }.filter { it !in present } }

    /**
     * Installs the port (not with [filesOnly], for a port installed by other means), then fetches the files of the Steam games in [chosen] and puts them where the port reads them. Each step is only
     * done if it is not done already: a port that is installed goes straight to its files, and a game already fetched is not fetched again.
     */
    fun install(manifest: PortManifest, platformId: String?, chosen: Set<String> = emptySet(), filesOnly: Boolean = false, refresh: Boolean = false) {
        synchronized(jobs) {
            if (jobs[manifest.id]?.isActive == true) {
                // Another game of the port asked for while one is downloading: it follows, and what is already there (the game both need) is not
                // downloaded again.
                val before = queued[manifest.id]
                queued[manifest.id] = QueuedInstall(manifest, platformId, before?.chosen.orEmpty() + chosen, refresh || before?.refresh == true)
                dataStore.markPending(PortDataStore.Pending(manifest.id, platformId, before?.chosen.orEmpty() + chosen, true, refresh))
                return
            }
            foreground.begin()
            // Remembered until it ends: a download left half done goes on when GamePort is opened again, as those of games do.
            dataStore.markPending(PortDataStore.Pending(manifest.id, platformId, chosen, filesOnly, refresh))
            _requested.update { it + (manifest.id to chosen) }
            jobs[manifest.id] = scope.launch {
                var next: QueuedInstall? = null
                try {
                    run(manifest, platformId, chosen, filesOnly, refresh)
                    dataStore.clearPending(manifest.id)
                    synchronized(jobs) { next = queued.remove(manifest.id) }
                    // The next one only follows a success: after a failure the player sees why, and asks again.
                    if (_states.value[manifest.id] is PortInstallState.Failed) next = null
                } catch (e: CancellationException) {
                    synchronized(jobs) { queued.remove(manifest.id) }
                    clear(manifest.id)
                    throw e
                } finally {
                    foreground.end()
                    File(context.cacheDir, "ports/${manifest.id}").deleteRecursively()
                }
                next?.let { follow ->
                    synchronized(jobs) { jobs.remove(manifest.id) }
                    install(follow.manifest, follow.platformId, follow.chosen, filesOnly = true, refresh = follow.refresh)
                }
            }
        }
    }

    private class QueuedInstall(val manifest: PortManifest, val platformId: String?, val chosen: Set<String>, val refresh: Boolean)

    private val queued = HashMap<String, QueuedInstall>()

    fun cancel(id: String) {
        dataStore.clearPending(id)
        synchronized(jobs) { jobs[id]?.cancel() }
    }

    /** Goes on with the installs that were left half done, the ones GamePort was closed on. */
    fun resumePending() {
        val requests = dataStore.pending().filter { synchronized(jobs) { jobs[it.portId]?.isActive != true } }
        if (requests.isEmpty()) return
        scope.launch {
            val manifests = catalog.load().ports.associateBy { it.id }
            requests.forEach { request ->
                val manifest = manifests[request.portId] ?: return@forEach dataStore.clearPending(request.portId)
                install(manifest, request.platformId, request.chosen, request.filesOnly, request.refresh)
            }
        }
    }

    /** The player left GamePort: what is being downloaded stops (a port is downloaded again from the start, it is one file). */
    fun stopForExit() {
        synchronized(jobs) { jobs.values.forEach { it.cancel() } }
    }

    fun dismiss(id: String) = clear(id)

    suspend fun uninstall(manifest: PortManifest): PackageGateway.Outcome =
        manifest.apk.packageName?.let { packages.uninstall(it) } ?: PackageGateway.Outcome.Failure("no package name")

    private fun clear(id: String) {
        _states.update { it - id }
        _requested.update { it - id }
    }

    private fun set(id: String, state: PortInstallState) = _states.update { it + (id to state) }

    private suspend fun run(manifest: PortManifest, platformId: String?, chosen: Set<String>, filesOnly: Boolean, refresh: Boolean) {
        val id = manifest.id
        val pkg = manifest.apk.packageName
        val signer = manifest.apk.signerSha256
        if (!ManifestValidator.isInstallable(manifest) || pkg == null || signer == null) return set(id, PortInstallState.Failed(PortError.NOT_INSTALLABLE))
        // The files the port plays come first: a port whose game is not found is not installed, as it could not start. They are downloaded
        // to the downloads of GamePort, and put where the port reads them once it is installed.
        val staged = downloadData(manifest, chosen, refresh) ?: run {
            // Steam would not give the game (not in the library, not signed in, no connection): files the player put in the drop folder are looked for.
            val failed = (_states.value[id] as? PortInstallState.Failed)?.error
            if (failed in STEAM_FAILURES && fromDropFolder(manifest, chosen)) {
                set(id, PortInstallState.Resolving)
                emptyList()
            } else return
        }
        // Already installed: only its files are left to do.
        if (filesOnly || (isInstalled(manifest) && !refresh)) return placeData(manifest, staged)
        set(id, PortInstallState.Resolving)
        val asset = try {
            val body = fetch("https://api.github.com/repos/${manifest.apk.source.repo}/releases/latest")
            ReleaseAssets.select(body, manifest.apk.assetPatternFor(platformId))
        } catch (e: IOException) {
            return set(id, PortInstallState.Failed(PortError.OFFLINE))
        } ?: return set(id, PortInstallState.Failed(PortError.NO_RELEASE))

        val folder = File(context.cacheDir, "ports/$id").apply { mkdirs() }
        val apk = File(folder, asset.name)
        set(id, PortInstallState.Downloading(0f, 0L))
        val sha = try {
            download(id, asset, apk)
        } catch (e: IOException) {
            return set(id, PortInstallState.Failed(PortError.DOWNLOAD))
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

        set(id, PortInstallState.Installing)
        when (val outcome = packages.install(listOf(apk))) {
            PackageGateway.Outcome.Success -> {
                dataStore.setApkInstalled(id, releaseKey(asset))
                dataStore.setApkLatest(id, releaseKey(asset))
                placeData(manifest, staged)
            }
            PackageGateway.Outcome.Cancelled -> clear(id)
            PackageGateway.Outcome.Conflict -> set(id, PortInstallState.Failed(PortError.INSTALL_REFUSED))
            is PackageGateway.Outcome.Failure -> set(id, PortInstallState.Failed(PortError.INSTALL_REFUSED)).also { android.util.Log.w(TAG, "install refused: ${outcome.reason}") }
        }
    }

    /**
     * Puts the game in the files the player brought where the port reads it: looks for it in the folder they chose, checks that it is all there
     * (against Steam's list of its files when that can be read, else by its key files), then moves it. Returns what is wrong, or null when done.
     */
    private suspend fun importManual(manifest: PortManifest, source: DataSource, folder: File): PortError? {
        val destination = manifest.data?.let { PortDestination.resolve(it.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory()) } ?: return PortError.NO_FILES
        if (destination.needsAllFilesAccess && !Environment.isExternalStorageManager()) return PortError.NEEDS_STORAGE_ACCESS
        val game = ManualFiles.locate(folder, source) ?: return PortError.MANUAL_NOT_FOUND
        val check = ManualFiles.check(game, source, expectedFiles(source))
        if (check is ManualFiles.Check.Missing) {
            android.util.Log.w(TAG, "${source.id}: the copy at ${game.path} lacks ${check.files.size} file(s), e.g. ${check.files.first()}")
            return PortError.MANUAL_INCOMPLETE
        }
        val placed = FilePlacement.place(game, destination.folder, source.include, source.rename)
        if (placed.isEmpty()) return PortError.MANUAL_NOT_FOUND
        dataStore.recordPlaced(manifest.id, source.id, placed.map { it to File(destination.folder, it).length() })
        dataStore.markFetched(manifest.id, source.id)
        dataStore.setOrigin(manifest.id, source.id, "manual")
        android.util.Log.i(TAG, "${source.id}: ${placed.size} file(s) of the player's copy at ${game.path} put in place (${check::class.simpleName})")
        return null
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
                val wanted = SteamAppFiles.depots(session, appId, branch).filter { it.id in source.depots }
                if (wanted.size != source.depots.size) return@runCatching null
                val listed = SteamAppFiles.files(session, appId, wanted, branch)
                if (listed.values.any { it == null }) null
                else listed.values.filterNotNull().flatten().groupBy({ it.path }, { it.size }).mapValues { it.value.toSet() }
            }.getOrNull()
        }
    }

    /** The games of [chosen] that are not on the device and that the drop folder holds: moved in. True when every one of them is there after. */
    private suspend fun fromDropFolder(manifest: PortManifest, chosen: Set<String>): Boolean {
        val data = manifest.data ?: return false
        val missing = data.sources.filter { it.type == "steam" && it.id in chosen && it.id !in gamesPresent(manifest) }
        if (missing.isEmpty()) return false
        val folder = dropFolder(manifest)
        return missing.all { importManual(manifest, it, folder) == null }
    }

    /**
     * Imports the game [sourceId] from a folder the player chose: where they put the files of a game that does not come from Steam. One job at a
     * time for the port, like an install; the state says what is wrong, if anything.
     */
    fun importFolder(manifest: PortManifest, sourceId: String, folder: File?) {
        val source = manifest.data?.sources?.firstOrNull { it.id == sourceId } ?: return
        synchronized(jobs) {
            if (jobs[manifest.id]?.isActive == true) return
            foreground.begin()
            _requested.update { it + (manifest.id to setOf(sourceId)) }
            jobs[manifest.id] = scope.launch {
                try {
                    set(manifest.id, PortInstallState.PlacingData)
                    val error = importManual(manifest, source, folder ?: dropFolder(manifest))
                    if (error != null) set(manifest.id, PortInstallState.Failed(error)) else clear(manifest.id)
                } catch (e: CancellationException) {
                    clear(manifest.id)
                    throw e
                } finally {
                    foreground.end()
                }
            }
        }
    }

    /** A game downloaded, waiting in the downloads of GamePort to be put where the port reads it. */
    private class Staged(val source: app.gameport.core.catalog.DataSource, val folder: File, val depots: Map<Int, Long>)

    /**
     * Downloads the Steam games of [chosen] that are not on the device yet to the downloads of GamePort. Returns what was downloaded (nothing when
     * there is nothing to do), or null when it failed: the reason is then the state of the port.
     */
    private suspend fun downloadData(manifest: PortManifest, chosen: Set<String>, refresh: Boolean): List<Staged>? {
        val id = manifest.id
        val data = manifest.data
        val present = gamesPresent(manifest)
        val sources = data?.sources.orEmpty().filter { it.type == "steam" && it.id in chosen }
        if (data == null || sources.isEmpty()) return emptyList()
        val storage = Environment.getExternalStorageDirectory()
        val destination = PortDestination.resolve(data.destination, manifest.apk.packageName, storage) ?: return emptyList()
        // The voices of the player's language are a depot of their own: they come with the game, and are added to a game placed without them.
        val locale = Locale.getDefault().language
        val steamLanguage = SteamLanguage.chosen(settings.gameLanguage.value, locale)
        val todo = sources.filter { refresh || it.id !in present || (steamLanguage != null && dataStore.depotsInstalled(id, it.id).isNotEmpty()) }
        if (todo.isEmpty()) return emptyList()
        if (destination.needsAllFilesAccess && !Environment.isExternalStorageManager()) return fail(id, PortError.NEEDS_STORAGE_ACCESS)
        // The connection to Steam is closed when nothing needs it: this asks for it again.
        runCatching { auth.restoreSession() }
        val session = sessions.current.value ?: return fail(id, PortError.NOT_SIGNED_IN)
        val staged = mutableListOf<Staged>()
        val fullCount = todo.count { refresh || it.id !in present }.coerceAtLeast(1)
        var fullDone = 0
        // The game asked for first, then what it needs.
        val primary = manifest.primaryGame(chosen)?.sourceId
        for (source in todo.sortedBy { if (it.id == primary) 0 else 1 }) {
            val full = refresh || source.id !in present
            val recorded = dataStore.depotsInstalled(id, source.id)
            // The name shown is the game that was asked for, whatever else comes with it (the game it needs, the voices of the player's language).
            val label = (manifest.primaryGame(chosen)?.name ?: source.label).inLanguage(locale).ifEmpty { source.id }
            val index = minOf(fullDone + 1, fullCount)
            val step = { progress: Float, speed: Long, checking: Boolean -> set(id, PortInstallState.FetchingData(label, index, fullCount, progress, speed, checking)) }
            step(0f, 0L, true)
            val branch = source.branch ?: "public"
            val appId = source.appId ?: return fail(id, PortError.NO_FILES)
            val depots = try {
                SteamAppFiles.depots(session, appId, branch)
            } catch (e: Exception) {
                return fail(id, PortError.OFFLINE)
            }
            val voices = steamLanguage?.let { l -> depots.filter { it.language == l } }.orEmpty()
            // Only the depots with a file the port reads: a game's files are split among several, and most are not needed. The catalog says
            // which when it knows; otherwise each depot is looked into (the other languages' depots not: only the player's has voices to take).
            val hinted = depots.filter { it.id in source.depots }
            var wanted: List<app.gameport.core.steam.session.SteamDepot> = when {
                !full -> voices
                source.depots.isNotEmpty() && hinted.size == source.depots.size -> hinted + voices.filter { it.id !in source.depots }
                else -> {
                    val candidates = depots.filter { it.language == null || it.language == steamLanguage }
                    val listed = try {
                        SteamAppFiles.files(session, appId, candidates, branch)
                    } catch (e: Exception) {
                        // Steam gives the key of a depot only to an account that owns the game.
                        return fail(id, PortError.NOT_OWNED)
                    }
                    if (listed.values.any { it == null }) return fail(id, PortError.DOWNLOAD)
                    candidates.filter { depot -> listed[depot.id].orEmpty().any { PathPattern.anyMatches(it.path, source.include) } }
                }
            }
            // A game already there only takes what is new or changed: a depot it was fetched from, in the same version, is not fetched again.
            if (!full || (refresh && recorded.isNotEmpty())) wanted = wanted.filter { recorded[it.id] != it.manifestId }
            if (wanted.isEmpty()) {
                if (full && recorded.isEmpty()) return fail(id, PortError.NO_FILES)
                continue
            }
            if (full) fullDone++
            android.util.Log.i(TAG, "${source.id}: app $appId branch $branch, depots to download ${wanted.map { it.id }} of ${depots.map { it.id }}")
            val folder = File(context.getExternalFilesDir("ports") ?: context.filesDir, "$id/${source.id}").apply { mkdirs() }
            val needed = wanted.sumOf { it.installBytes }
            if (needed + SPACE_MARGIN > folder.usableSpace) return fail(id, PortError.NOT_ENOUGH_SPACE)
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
                for (depot in orderDepots(session, appId, wanted, branch)) {
                    var receivedNow = 0L
                    downloader.download(appId, listOf(depot.id), folder, mapOf(depot.id to depot.downloadBytes), branch) { fraction, received ->
                        receivedNow = received
                        val overall = if (fraction < 0f) -1f else ((doneBytes + fraction * depot.downloadBytes) / totalBytes).toFloat().coerceIn(0f, 1f)
                        val reading = meter.update(overall, receivedBefore + received)
                        step(reading.progress, reading.bytesPerSecond, reading.verifying)
                    }
                    doneBytes += depot.downloadBytes
                    receivedBefore += receivedNow
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "download of ${source.id} failed", e)
                // Steam refuses a game the account has no licence for: said as it is, not as a download that failed.
                return fail(id, if (e.message.orEmpty().contains("not available from this account")) PortError.NOT_OWNED else PortError.DATA_FAILED)
            }
            // What the downloader says is done is checked against the manifest: a file missing or of another size means the download is not
            // finished (a placeholder is created before its content), and nothing incomplete is ever put where the port reads it.
            val expected = try { SteamAppFiles.files(session, appId, wanted, branch) } catch (e: Exception) { null }
            if (expected != null && expected.values.none { it == null }) {
                // The same path can be in several depots (a patch depot over the base one): the file is right when it has the size of one of them.
                val sizes = expected.values.filterNotNull().flatten().filter { it.size > 0 && PathPattern.anyMatches(it.path, source.include) }
                    .groupBy({ it.path }, { it.size })
                val bad = sizes.filter { (path, accepted) ->
                    // Folders are in the manifest too, with no size: only files are looked at.
                    val file = File(folder, path)
                    !file.isFile || file.length() !in accepted
                }.map { (path, accepted) -> DepotFile(path, accepted.first()) }
                if (bad.isNotEmpty()) {
                    android.util.Log.w(TAG, "${source.id}: ${bad.size} file(s) incomplete after the download, e.g. ${bad.first().path} (${File(folder, bad.first().path).length()} bytes, expected ${bad.first().size})")
                    bad.forEach { File(folder, it.path).delete() }
                    File(folder, ".DepotDownloader").deleteRecursively()
                    return fail(id, PortError.DATA_FAILED)
                }
            }
            android.util.Log.i(TAG, "${source.id}: downloaded and checked")
            staged += Staged(source, folder, wanted.associate { it.id to it.manifestId })
        }
        return staged
    }

    /**
     * The order the depots are downloaded in: by number, except that a depot never comes after another that would be emptied by it. A depot can
     * list a file with no content (a placeholder) that another lists with its content: written last, the placeholder would empty the real file.
     */
    private suspend fun orderDepots(session: app.gameport.core.steam.session.SteamSession, appId: Int, depots: List<app.gameport.core.steam.session.SteamDepot>, branch: String): List<app.gameport.core.steam.session.SteamDepot> {
        val byId = depots.sortedBy { it.id }
        if (byId.size < 2) return byId
        val listed = try { SteamAppFiles.files(session, appId, byId, branch) } catch (e: Exception) { return byId }
        if (listed.values.any { it == null }) return byId
        // The paths each depot lists empty, and those it lists with content.
        val empty = byId.associate { depot -> depot.id to listed[depot.id].orEmpty().filter { it.size == 0L }.map { it.path }.toSet() }
        val full = byId.associate { depot -> depot.id to listed[depot.id].orEmpty().filter { it.size > 0L }.map { it.path }.toSet() }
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

    private fun fail(id: String, error: PortError): List<Staged>? {
        set(id, PortInstallState.Failed(error))
        return null
    }

    /** Puts what was downloaded where the port reads it, and forgets the downloads. */
    private fun placeData(manifest: PortManifest, staged: List<Staged>) {
        val id = manifest.id
        val data = manifest.data
        val destination = data?.let { PortDestination.resolve(it.destination, manifest.apk.packageName, Environment.getExternalStorageDirectory()) }
        if (staged.isEmpty() || destination == null) return clear(id)
        set(id, PortInstallState.PlacingData)
        for (item in staged) {
            val placed = FilePlacement.place(item.folder, destination.folder, item.source.include, item.source.rename)
            item.folder.deleteRecursively()
            if (placed.isEmpty()) return set(id, PortInstallState.Failed(PortError.NO_FILES))
            dataStore.recordPlaced(id, item.source.id, placed.map { it to File(destination.folder, it).length() })
            dataStore.markFetched(id, item.source.id)
            dataStore.setOrigin(id, item.source.id, "steam")
            // What it was fetched from, to tell later when Steam has a newer build of it.
            val before = dataStore.depotsInstalled(id, item.source.id)
            dataStore.setDepotsInstalled(id, item.source.id, before + item.depots)
            dataStore.setDepotsLatest(id, item.source.id, dataStore.depotsLatest(id, item.source.id) + item.depots)
        }
        clear(id)
    }

    /** The latest release file of [manifest] for this device, or null when GitHub does not answer or the release has none of the right name. */
    suspend fun latestAsset(manifest: PortManifest, platformId: String?): ReleaseAsset? = try {
        ReleaseAssets.select(fetch("https://api.github.com/repos/${manifest.apk.source.repo}/releases/latest"), manifest.apk.assetPatternFor(platformId))
    } catch (e: IOException) {
        null
    }

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json").header("User-Agent", "GamePort").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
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
                            set(id, PortInstallState.Downloading(if (total > 0) (received.toFloat() / total).coerceIn(0f, 0.99f) else 0f, speed.update(received)))
                        }
                        if (!isActive) throw CancellationException()
                    }
                }
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        /** What tells one release file from another: its SHA-256 when GitHub gives it, else its tag and size. */
        fun releaseKey(asset: ReleaseAsset): String = asset.sha256 ?: "${asset.tag}:${asset.size}"


        const val TAG = "GPPorts"
        const val SPACE_MARGIN = 256L * 1024 * 1024
        const val EXPECTED_MS = 30_000L

        /** What Steam can fail with that the files of the player can stand in for. */
        private val STEAM_FAILURES = setOf(PortError.NOT_OWNED, PortError.NOT_SIGNED_IN, PortError.OFFLINE, PortError.DOWNLOAD, PortError.DATA_FAILED, PortError.NO_FILES)
    }
}
