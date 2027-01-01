package app.gameport.core.install

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import android.os.Environment
import app.gameport.core.model.AndroidDepot
import app.gameport.core.model.Game
import app.gameport.core.model.InstallError
import app.gameport.core.model.ExpansionCheck
import app.gameport.core.model.InstallState
import app.gameport.core.model.stage
import app.gameport.core.model.LaunchOptions
import app.gameport.core.model.UpdateChannels
import app.gameport.core.model.reportable
import app.gameport.core.model.ObbNames
import app.gameport.core.model.ObbTroubleshoot
import app.gameport.core.model.TroubleshootAdvice
import app.gameport.core.model.Troubleshooting
import app.gameport.core.model.RenamedPackages
import app.gameport.core.model.PackageNameMode
import app.gameport.core.model.DisguiseState
import app.gameport.core.model.SavesProof
import app.gameport.core.model.SavesQuestion
import app.gameport.core.model.StoreDisguise
import app.gameport.core.model.WorkaroundMode
import app.gameport.core.model.StorageAccess
import app.gameport.core.model.VersionOption
import app.gameport.core.model.AuthState
import app.gameport.core.model.vr.VrPlatforms
import app.gameport.core.settings.GameDefaults
import app.gameport.core.patch.GamePatcher
import app.gameport.core.patch.ApkPatch
import app.gameport.core.model.SteamFramePluginState
import app.gameport.core.patch.PatchCatalog
import app.gameport.core.patch.PatchContext
import app.gameport.core.patch.PatchVersioning
import app.gameport.core.patch.patches.GamePortRemovalPatch
import app.gameport.core.patch.patches.PackageRenamePatch
import app.gameport.core.patch.patches.PatchVersionPatch
import app.gameport.core.patch.patches.VrLauncherPatch
import app.gameport.core.steam.GameDownloader
import app.gameport.core.steam.SteamAuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Download -> install -> forget the download. Downloads live in the app's own external folder and
 * are deleted as soon as the install succeeded; they are kept only when it failed or was
 * dismissed, so a retry does not start from zero, and removed on cancel or uninstall.
 */
@Singleton
class GameInstallRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val foreground: ForegroundWork,
    private val downloader: GameDownloader,
    private val auth: SteamAuthRepository,
    private val patcher: GamePatcher,
    private val packages: PackageGateway,
    private val installed: InstalledGames,
    private val incomplete: IncompleteInstalls,
    private val handoff: ExpansionHandoff,
    private val builds: InstalledBuilds,
    private val verdicts: ExpansionVerdicts,
    private val updates: GameUpdatesRepository,
    private val library: app.gameport.core.steam.SteamLibraryRepository,
    private val achievements: app.gameport.core.steam.AchievementsRepository,
    private val playHistory: app.gameport.core.settings.PlayHistoryStore,
    private val gate: UpdateGate,
    private val events: GameEventLog,
    private val launchOptions: app.gameport.core.steam.LaunchOptionsRepository,
    private val shopDlc: app.gameport.core.steam.ShopDlcIds,
    private val gameSettings: app.gameport.core.settings.GameSettingsStore,
    private val gameDefaults: GameDefaults,
    private val launchRecords: app.gameport.core.settings.LaunchRecords,
    private val runRecords: app.gameport.core.settings.RunRecords,
    private val reinstallNotice: app.gameport.core.settings.ReinstallNoticeStore,
    private val userSettings: app.gameport.core.settings.UserSettings,
    private val memoryNotice: MemoryNotice,
    private val savesBeforeRemoval: SavesBeforeRemoval,
    private val flatByContent: app.gameport.core.settings.FlatByContent,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val operations = MutableStateFlow<Map<Int, InstallState>>(emptyMap())
    /** What is being done with an extra content (DLC) of an installed game, by game: one at a time. */
    private val dlcWork = MutableStateFlow<Map<Int, app.gameport.core.model.DlcWork>>(emptyMap())
    private val jobs = HashMap<Int, Job>()

    /** An install under another name that waits for the player's word (see [savesQuestions]): what it was asked with. */
    private class HeldMove(val patches: List<ApkPatch>, val disguise: Boolean)

    private val heldMoves = java.util.concurrent.ConcurrentHashMap<Int, HeldMove>()
    private val _savesQuestions = MutableStateFlow<Map<Int, SavesQuestion>>(emptyMap())
    private val keptCopies = KeptCopiesStore(context)
    private val leftCopies = LeftCopies(savesBeforeRemoval, keptCopies, ask = ::askAboutSaves, note = events::note, isInstalled = packages::isInstalled, remove = ::removeCopyNow)

    /** The extra content chosen for the game being installed, by game: what the page shows from the start of the install. Gone when the install is over. */
    private val extrasPlan = MutableStateFlow<Map<Int, List<app.gameport.core.model.ExtraPlanItem>>>(emptyMap())
    /** The games whose installation goes on with the extra content chosen with them: they are not offered to play yet, nor taken for installed, until it is in place. */
    private val installingExtra: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val paused = java.util.Collections.synchronizedSet(HashSet<Int>())
    private val repatching = java.util.Collections.synchronizedSet(HashSet<Int>())
    /** True while a game, or a port, is being downloaded, patched or installed. */
    val isBusy: StateFlow<Boolean> = foreground.busy
    private val _uninstalled = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** The package name of each game that was just uninstalled, for what is kept about it elsewhere. */
    val uninstalled: kotlinx.coroutines.flow.SharedFlow<String> = _uninstalled
    // Declared before the init block below, which starts work at once on other threads: a property declared after it can still be null when that work reads it.
    /** Games being installed over right now: their copy kept aside belongs to that install, which puts it back itself. */
    private val steppingAside = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val realignPrefs = context.getSharedPreferences("gameport_apk_realign", android.content.Context.MODE_PRIVATE)
    private val signatureRepairPrefs = context.getSharedPreferences("gameport_signature_repair", android.content.Context.MODE_PRIVATE)
    /** The games whose own name Android refused on this device (see [NameConflict]). */
    private val refusedNamePrefs = context.getSharedPreferences("gameport_refused_names", android.content.Context.MODE_PRIVATE)

    init {
        // Closing GamePort stops "patch all": nobody is looking at it any more.
        InstallForegroundService.onClosed = ::cancelPatchAll
        // A game patched again gets a higher version code and its expansion files must follow, even when it is started from the
        // library of the device and not from here. This is done when the install ends, and again at every change of packages.
        scope.launch { packages.packageChanges().collect { alignAllObbVersions(); runCatching { detectFlatInstalled() } } }
        // The games already installed are looked at too, once for each version: the ones found to be flat are listed and started as such without any move from the player.
        scope.launch { kotlinx.coroutines.delay(RESUME_DELAY_MS); runCatching { detectFlatInstalled() } }
        // What a work cut short left behind for good is removed, connected or not: it can weigh as much as the game.
        scope.launch { kotlinx.coroutines.delay(RESUME_DELAY_MS); runCatching { removeLeftovers() } }
        // Downloads that were cut short (GamePort closed, the system stopped it, the connection lost) go on by themselves once signed in.
        scope.launch {
            auth.authState.first { it is AuthState.SignedIn }
            kotlinx.coroutines.delay(RESUME_DELAY_MS)
            resumeInterrupted()
        }
        // A game whose APK is of another build than its expansion files (a repair that placed the files of a newer build) is put right by itself, once signed in.
        scope.launch {
            auth.authState.first { it is AuthState.SignedIn }
            kotlinx.coroutines.delay(RESUME_DELAY_MS)
            runCatching { realignApksWithFiles() }
            // Then the expansion files of every installed game are named by the rule with the plan of their build, and only the files still missing are downloaded.
            runCatching { expansionRepair.withLock { repairExpansionFiles() } }
            // A game whose APK carries a fingerprint check needs its original signing certificate kept at install time: on an install made before this was written down, the APK is
            // downloaded again and the game is repaired here.
            runCatching { repairMissingSignatures() }
        }
    }

    /**
     * Looks at the files of a game for VR code (see [app.gameport.core.patch.NoVrCode]) and keeps what it found for the library, the game's page and the way it starts. A version
     * without any is flat whatever Steam lists it as; a later version that brings some makes it a VR game again.
     */
    private fun detectFlat(appId: Int, files: List<File>, versionCode: Long = 0L): Boolean {
        // A file that cannot be read now (an APK being replaced) tells nothing: what was known stays, and the game is looked at again.
        val flat = app.gameport.core.patch.NoVrCode.verdict(files.filter { it.isFile }) ?: return flatByContent.isFlat(appId)
        if (flat != flatByContent.isFlat(appId)) events.note(appId, if (flat) "no native code and nothing that asks for VR in the files of the game: it is a flat game, listed with them and started in a normal window" else "the files of the game hold VR code: it is a VR game")
        flatByContent.record(appId, flat, versionCode)
        return flat
    }

    private fun detectFlatInstalled() {
        for ((appId, packageName) in installed.all()) {
            val code = packages.versionCodeOf(packageName) ?: continue
            if (flatByContent.checkedVersion(appId) == code) continue
            val files = packages.apkFilesOf(packageName).filter { it.isFile }
            if (files.isNotEmpty()) detectFlat(appId, files, code)
        }
    }

    private val obbRepairPrefs = context.getSharedPreferences("gameport_obb_repair", android.content.Context.MODE_PRIVATE)

    /** One repair of the expansion files at a time: each one starts by emptying the folder they download to. */
    private val expansionRepair = Mutex()
    private val storageRetryPrefs = context.getSharedPreferences("gameport_storage_repair", android.content.Context.MODE_PRIVATE)
    private val storageRepairStarted = java.util.concurrent.atomic.AtomicBoolean()

    /**
     * On Android 10 and earlier, once the storage permission is given: puts right, without the player doing anything, what GamePort could not do without it. The installs
     * left without their expansion files go on, the installed games get their missing files, and their names follow. Once for each start of GamePort.
     */
    fun repairAfterStorageAccess() {
        if (!SharedStorageAccess.usesPermission() || !SharedStorageAccess.granted(context) || storageRepairStarted.get()) return
        scope.launch {
            // The one try of this start is not used up before it can reach Steam: it waits for the connection, and for an update of GamePort to be over.
            kotlinx.coroutines.flow.combine(auth.authState, auth.offline, gate.updating) { state, offline, updating -> state is AuthState.SignedIn && !offline && !updating }.first { it }
            if (!storageRepairStarted.compareAndSet(false, true)) return@launch
            // The system gives the process its new view of the storage a moment after the answer.
            kotlinx.coroutines.delay(RESUME_DELAY_MS)
            runCatching { retryInstallsWithoutExpansion() }
            runCatching { expansionRepair.withLock { repairExpansionFiles() } }
            runCatching { alignAllObbVersions() }
        }
    }

    /** Takes the mark of failure off the installs that stopped at the expansion files, then lets them go on like any interrupted work (see [resumeInterrupted]). */
    private suspend fun retryInstallsWithoutExpansion() {
        if (auth.offline.value || gate.updating.value) return
        withContext(Dispatchers.IO) {
            for ((appId, packageName) in incomplete.all()) {
                val failed = File(downloadDirectory(appId), FAILED_FILE)
                val retry = StorageRepair.retries(
                    failed = failed.exists(),
                    alreadyRetried = storageRetryPrefs.getBoolean(appId.toString(), false),
                    installed = packages.isInstalled(packageName) && !belongsToOtherGamePort(packageName),
                    busy = isBusy(appId),
                ) { canWriteObbFolder(packageName) }
                if (!retry || !failed.delete()) continue
                storageRetryPrefs.edit().putBoolean(appId.toString(), true).apply()
                events.note(appId, "the storage access is given: the install left without its expansion files goes on")
            }
        }
        resumeInterrupted()
    }

    /**
     * Puts right the expansion files of every installed game without the player doing anything, whatever an older GamePort left (see `notes` of the rule in
     * `app.gameport.hook.ObbRule`): the plan of the installed build is read from Steam's manifest when it was not written down, the rule renames what it can, and the files that
     * are nowhere in the folder are downloaded alone (not the game, not its other files), placed, and named. Nothing is deleted; a file in the way is replaced only once the
     * new one is complete. Each build and set of missing files is tried a bounded number of times ([ExpansionRepairAttempts]).
     */
    private suspend fun repairExpansionFiles() {
        // What a download of an earlier start left (GamePort closed meanwhile) is never placed: each try starts from nothing.
        withContext(Dispatchers.IO) { runCatching { expansionRepairRoot().deleteRecursively() } }
        for ((appId, packageName) in installed.all()) {
            if (auth.offline.value || gate.updating.value) return
            if (!packages.isInstalled(packageName) || belongsToOtherGamePort(packageName) || jobs[appId]?.isActive == true || appId in incomplete.all()) continue
            val build = builds.get(appId) ?: continue
            if (build.manifests.isEmpty() || build.expansionBytes == 0L) continue
            val trusted = build.expansionPlan != null && build.expansionPlanSource in setOf(InstalledBuild.PLAN_FROM_INSTALL, InstalledBuild.PLAN_FROM_STEAM)
            if (!trusted) {
                val plan = planFromManifests(appId, packageName, build.manifests) ?: continue
                builds.get(appId)?.let { builds.put(appId, it.copy(expansionPlan = plan.map { file -> file.encode() }, expansionPlanSource = InstalledBuild.PLAN_FROM_STEAM)) }
                events.note(appId, "the expansion files of the installed build read from Steam: ${plan.size} file(s)")
            }
            val recorded = builds.get(appId)?.expansionPlanSource == InstalledBuild.PLAN_FROM_INSTALL
            val (outcome, repair) = withContext(Dispatchers.IO) {
                runCatching {
                    val input = obbRuleInput(packageName) ?: return@runCatching null
                    val outcome = runObbRule(packageName) ?: return@runCatching null
                    // The gate reads the folder as it is after the renames.
                    val after = input.copy().folder(app.gameport.hook.ObbRule.FolderFs(obbFolder(packageName)).list())
                    val decision = app.gameport.hook.ObbRule.decide(after, null)
                    val repair = app.gameport.hook.ObbRule.repairable(after, decision, recorded)
                    if (decision.missing.isNotEmpty()) appendObbJournal(packageName, repair.journal())
                    outcome to repair
                }.getOrNull()
            } ?: continue
            if (outcome.stopped || repair.allowed.isEmpty()) {
                if (repair.refused.isNotEmpty()) events.note(appId, "${repair.refused.size} expansion file(s) seem missing and are not downloaded: ${repair.refused.take(3).joinToString("; ")}${if (repair.refused.size > 3) " and more" else ""}")
                continue
            }
            downloadMissingExpansion(appId, packageName, build.manifests, repair.allowed.map { it.name }.toSet())
        }
    }

    private fun expansionRepairRoot() = context.getExternalFilesDir("expansion-repair") ?: File(context.filesDir, "expansion-repair")

    /**
     * The plan of a build from Steam's manifests: the files a download of those depots would place ([ExpansionFiles.planFromDepot], the install's own choice: an obb folder
     * when the depot has one, never the unpacked APK nor the build's debug files), under the path each is placed at, with pieces of its content. Null when a manifest cannot be read.
     */
    private suspend fun planFromManifests(appId: Int, packageName: String, manifests: Map<Int, Long>): List<app.gameport.hook.ObbRule.PlanFile>? {
        val listed = manifests.flatMap { (depotId, manifestId) ->
            val files = downloader.manifestEntries(appId, depotId, manifestId) ?: return null
            files.map { file -> app.gameport.hook.ObbRule.PlanFile(file.path, file.size, file.chunks.map { app.gameport.hook.ObbRule.Chunk(it.offset, it.length, it.adler) }) }
        }
        return ExpansionFiles.planFromDepot(listed, packageName, originalPackageOf(packageName))
    }

    /** Downloads only the expansion files [missing] names (paths under the game's folder) from the installed build, places and names them. Bounded per build and set of files. */
    private suspend fun downloadMissingExpansion(appId: Int, packageName: String, manifests: Map<Int, Long>, missing: Set<String>) {
        val key = manifests.toSortedMap().entries.joinToString(",") { "${it.key}:${it.value}" } + "|" + missing.sorted().joinToString(",")
        val (allowed, next) = ExpansionRepairAttempts.next(obbRepairPrefs.getString(appId.toString(), null), key)
        if (!allowed) return
        if (!withContext(Dispatchers.IO) { canWriteObbFolder(packageName) }) {
            events.note(appId, "${missing.size} expansion file(s) missing (${missing.joinToString()}), and GamePort cannot write the game's folder: nothing is downloaded")
            return
        }
        obbRepairPrefs.edit().putString(appId.toString(), next).apply()
        events.note(appId, "${missing.size} expansion file(s) missing: only those are downloaded (${missing.joinToString()})")
        val directory = File(expansionRepairRoot(), appId.toString())
        val original = originalPackageOf(packageName)
        try {
            directory.deleteRecursively()
            directory.mkdirs()
            // Only the paths the install's own choice places (read on the whole list of the depots), and of those only the missing ones.
            val listed = manifests.mapValues { (depotId, manifestId) -> downloader.manifestEntries(appId, depotId, manifestId)?.map { it.path } ?: return }
            val placed = ExpansionFiles.selectPaths(listed.values.flatten(), packageName, original)
            val wanted = placed.filter { it.second in missing }.map { it.first.replace('\\', '/') }.toSet()
            if (wanted.isEmpty()) return
            for ((depotId, manifestId) in manifests) {
                if (listed[depotId].orEmpty().none { it.replace('\\', '/') in wanted }) continue
                downloader.downloadFiles(appId, depotId, manifestId, directory, { path -> path.replace('\\', '/') in wanted }) { }
            }
            withContext(Dispatchers.IO) {
                val problems = mutableListOf<String>()
                val placement = ExpansionFiles.placeAndName(directory, obbFolder(packageName), packageName, PATCHED_DIR, runCatching { obbRuleInput(packageName) }.getOrNull(), problems, replaceOlder = false, original = original)
                placement.outcome?.let { noteObbJournal(packageName, "download of the missing files", it, obbFolder(packageName)) }
                events.note(appId, "missing expansion files placed: ${placement.placed.joinToString().ifEmpty { "none" }}" + if (problems.isEmpty()) "" else ", problems: ${problems.joinToString("; ")}")
                runCatching { runObbRule(packageName) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            events.failure(appId, "downloading the missing expansion files", e)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { directory.deleteRecursively() }
        }
    }

    /**
     * Puts right every installed game whose APK is of another build than its expansion files (see [ExpansionRelease]), without the player doing anything: the APK of the
     * build the files belong to is fetched alone (a few dozen megabytes, not the gigabytes of data) and installed over, which asks only for the system's own confirmation. Each
     * pair of versions is tried once: a game whose two names never agree (another way of numbering) is not downloaded again at every start.
     */
    private suspend fun realignApksWithFiles() {
        if (auth.offline.value || gate.updating.value) return
        for ((appId, packageName) in installed.all()) {
            if (!packages.isInstalled(packageName) || belongsToOtherGamePort(packageName) || jobs[appId]?.isActive == true || appId in incomplete.all()) continue
            val releaseInfo = runCatching { File(obbFolder(packageName), "ReleaseInfo.txt").takeIf { it.isFile }?.readText() }.getOrNull() ?: continue
            val installedName = packages.versionNameOf(packageName)
            if (!ExpansionRelease.apkBehindFiles(installedName, releaseInfo)) continue
            val wanted = ExpansionRelease.projectVersion(releaseInfo) ?: continue
            val pair = "$installedName|$wanted"
            if (realignPrefs.getString(appId.toString(), null) == pair) continue
            val manifests = builds.get(appId)?.manifests?.takeIf { it.isNotEmpty() } ?: continue
            val game = kotlinx.coroutines.withTimeoutOrNull(RESUME_LOOKUP_MS) { library.observeGame(appId).first() } ?: continue
            realignPrefs.edit().putString(appId.toString(), pair).apply()
            events.note(appId, "the APK on the device is build $installedName and its expansion files are build $wanted: the APK of the files' build is installed, nothing else is downloaded")
            installApkOnly(game, ApkRealign(manifests, wanted))
        }
    }

    /**
     * An installed game whose APK carries a fingerprint check ([SignatureSensitiveGames]) and whose record has no original signing certificate: downloaded once more from the
     * same build to read and keep the certificate (the installed APK is the re-signed one, so it is the Steam depots' copy that holds the original). The prefs are written at the
     * end of the install (see [markSignatureRepairDone]), not here, so a run that was cut short (GamePort closed, download cancelled) is tried again at the next start instead of
     * leaving the game in a bad state for ever; an install that finished without a certificate is marked so the download is not made again and again.
     */
    private suspend fun repairMissingSignatures() {
        if (auth.offline.value || gate.updating.value) return
        for ((appId, packageName) in installed.all()) {
            if (appId !in SignatureSensitiveGames.APP_IDS) continue
            if (!packages.isInstalled(packageName) || belongsToOtherGamePort(packageName) || jobs[appId]?.isActive == true || appId in incomplete.all()) continue
            val recorded = builds.get(appId) ?: continue
            if (recorded.originalSigningCerts != null) continue
            val installedName = packages.versionNameOf(packageName) ?: continue
            if (signatureRepairPrefs.getString(appId.toString(), null) == installedName) continue
            val manifests = recorded.manifests.takeIf { it.isNotEmpty() } ?: continue
            val game = kotlinx.coroutines.withTimeoutOrNull(RESUME_LOOKUP_MS) { library.observeGame(appId).first() } ?: continue
            events.note(appId, "the game's APK carries a fingerprint check and no original signing certificate was kept: the APK of build $installedName is downloaded again to read the certificate")
            installApkOnly(game, ApkRealign(manifests, installedName))
        }
    }

    /**
     * Writes the record that the signature repair has run to its end for this installed build, so [repairMissingSignatures] does not download the game again at every start. Called
     * from [installUnlocked] once the realign install has succeeded, whether a certificate could be read or not: only an install that was cut short or failed is tried again.
     */
    private fun markSignatureRepairDone(appId: Int, installedName: String) {
        signatureRepairPrefs.edit().putString(appId.toString(), installedName).apply()
    }

    /** How many games download at once is the player's choice (2 unless changed); the installs that follow go one after the other, see [PackageGateway.install]. */
    private val downloadSlots = DownloadSlots(userSettings.downloadsAtOnce)
    private val patchLock = Mutex()

    fun observe(appId: Int): Flow<InstallState> =
        combine(operations, packages.packageChanges()) { ops, _ -> stateOf(appId, ops) }

    /** The extra content chosen for the install of [appId], in the order it is put in place; empty when none or when no install is going. */
    fun observeExtras(appId: Int): Flow<List<app.gameport.core.model.ExtraPlanItem>> = extrasPlan.map { it[appId].orEmpty() }.distinctUntilChanged()

    /**
     * The installed games whose update is going on, or was cut short and is about to go on: a spinner shows on their cover instead of the
     * "update available" mark. A paused or failed update is not going on, so the mark stays.
     */
    fun observeUpdating(): Flow<Set<Int>> =
        combine(operations, packages.packageChanges()) { ops, _ ->
            installed.all().filter { (appId, pkg) -> packages.isInstalled(pkg) && isUpdating(appId, ops) }.keys
        }.flowOn(Dispatchers.IO) // Packages and files are read: never on the thread that draws.

    private fun isUpdating(appId: Int, ops: Map<Int, InstallState>): Boolean {
        // Nothing is waiting to go on again while GamePort is offline or replacing itself: the resume does not start then.
        if (ops[appId] == null && (auth.offline.value || gate.updating.value)) return false
        val directory = downloadDirectory(appId)
        return InterruptedWork.updating(ops[appId], File(directory, UPDATE_FILE).exists(), File(directory, PAUSED_FILE).exists(), File(directory, FAILED_FILE).exists())
    }

    /** Every game that is being installed, left half-installed, or installed: the downloads page. */
    fun observeAll(): Flow<Map<Int, InstallState>> =
        combine(operations, packages.packageChanges()) { ops, _ ->
            (ops.keys + installed.all().keys + incomplete.all().keys + leftoverIds()).associateWith { stateOf(it, ops) }
                .filterValues { it !is InstallState.NotInstalled }
        }.flowOn(Dispatchers.IO)

    private fun stateOf(appId: Int, ops: Map<Int, InstallState>): InstallState =
        ops[appId]
            // The APK is on the device but the game's data is not in place: not installed, and said so until it is put right or removed. Looked at before the
            // list of installed games, which can still hold the entry of the version this one replaced.
            ?: incomplete.all()[appId]?.takeIf(packages::isInstalled)?.let {
                // Stopped half way, with its download there: it goes on, nothing failed.
                if (hasLeftovers(appId) && !File(downloadDirectory(appId), FAILED_FILE).exists()) InstallState.Interrupted else InstallState.Failed(InstallError.ExpansionFiles)
            }
            ?: installed.all()[appId]?.takeIf(packages::isInstalled)?.let { InstallState.Installed(it, otherGamePortOf(it)) }
            ?: if (hasLeftovers(appId)) InstallState.Interrupted else InstallState.NotInstalled

    internal fun leftoverIds(): List<Int> =
        downloadsRoot().listFiles { file -> file.isDirectory && file.list()?.isNotEmpty() == true }
            ?.mapNotNull { it.name.toIntOrNull() }.orEmpty()

    /** Stops everything and deletes all downloaded data. Installed games are left alone. */
    fun discardAll() {
        jobs.values.forEach { it.cancel() }
        downloadsRoot().deleteRecursively()
        operations.update { emptyMap() }
    }

    /**
     * Installs the base game plus the chosen [dlc] (only DLC the account owns is fetched). With
     * null, an interrupted install continues with the choice it started with.
     */
    fun install(game: Game, dlc: Set<Int>? = null) {
        if (isGone(game)) return
        install(game, dlc, disguised = false)
    }

    /** [disguised]: the copy this install replaces, removed just before, had been given the disguise by the general setting: the new one keeps it. */
    private fun install(game: Game, dlc: Set<Int>?, disguised: Boolean) = synchronized(jobs) { installUnlocked(game, dlc, null, disguised) }

    /** No licence grants the game any more: nothing of it is downloaded, resumed, updated or reinstalled. */
    private fun isGone(game: Game) = game.ownership == app.gameport.core.model.Ownership.GONE

    /**
     * An installed game whose APK is of another build than its expansion files: the APK of the build the files belong to ([manifests] are the ones recorded when the
     * files were placed, [version] the version name that APK must have) replaces the installed one, and nothing else is downloaded or moved.
     */
    private class ApkRealign(val manifests: Map<Int, Long>, val version: String)

    private fun installApkOnly(game: Game, realign: ApkRealign) {
        if (isGone(game)) return
        synchronized(jobs) {
            // A game without its data has the rest of it in the download folder this would use: its install goes on instead (see [resumeInterrupted]).
            if (game.appId !in incomplete.all()) installUnlocked(game, builds.get(game.appId)?.dlc.orEmpty(), realign)
        }
    }

    /** What a patch of [game], downloaded in [directory], is told. */
    private fun patchContext(game: Game, account: app.gameport.core.model.SteamAccount, directory: File, realign: ApkRealign?, shimFiles: Pair<String?, String?>, ownedDlc: List<Int>?, flat: Boolean, apk: File): PatchContext {
        settleGivenDisguise(game.appId, apk, flat)
        return PatchContext(game.appId, account.steamId, account.displayName, if (flat) false else game.androidBuild?.isVr?.let { it && packages.isHeadset }, gameName = game.name, installedVersionCode = installed.all()[game.appId]?.let(packages::versionCodeOf), keepVersionCode = downloadHasExpansion(directory) || installed.all()[game.appId]?.let { planHasExpansion(game.appId, it) } == true, vrGameActivity = gameSettings.get(game.appId).openInVr, ovrPluginStandIn = gameSettings.get(game.appId).ovrPluginStandIn, ovrPluginListed = app.gameport.core.model.OvrPluginStandIn.listed(gameDefaults.list, game.appId, packages.vrFamily), allowPassthrough = app.gameport.core.model.PassthroughGames.declared(gameSettings.get(game.appId).passthrough, game.appId, packages.vrFamily, gameDefaults.list.passthrough), achievementDefinitions = shimFiles.first, achievementsEarned = shimFiles.second, ownedDlc = ownedDlc, missingDlc = missingDlcOf(game), familyShared = familySharedOf(game), hasExpansionFiles = downloadHasExpansion(directory) || realign != null, deviceFamily = packages.vrFamily, deviceSdk = packages.deviceSdk, metaHighRefresh = gameSettings.get(game.appId).refreshRate != 0, renamedPackage = renamedPackageFor(game.appId), restorePackageName = restorePackageNameFor(game.appId), owner = context.packageName, storeDisguise = disguiseInForce(game.appId), allFilesAccess = gameSettings.get(game.appId).allFilesAccess)
    }

    /** The head start of [game]'s patch: its APK, patched while the files beside it are still downloading (see [EarlyPatch]). Ends with [job]. */
    private fun earlyPatchFor(game: Game, directory: File, realign: ApkRealign?, installBytes: Long, job: kotlinx.coroutines.Job): EarlyPatch<PatchContext> {
        val prefix = "$EARLY_PREFIX${game.appId}-"
        // What a run that was killed left behind.
        downloadsRoot().listFiles { file -> file.isDirectory && file.name.startsWith(prefix) }?.forEach { it.deleteRecursively() }
        val early = EarlyPatch(
            scope,
            File(downloadsRoot(), prefix + System.nanoTime()),
            keyFor = key@{ apk ->
                if (realign != null || installBytes - apk.length() < MIN_BYTES_BESIDE_FOR_AN_EARLY_PATCH) return@key null
                if (findApks(directory).singleOrNull()?.canonicalFile != apk.canonicalFile) return@key null
                val account = (auth.authState.value as? AuthState.SignedIn)?.account ?: return@key null
                runCatching { gameDefaults.refreshIfStale(GameDefaults.FOR_A_PATCH_MS) }
                patchContext(game, account, directory, realign, shimAchievements(game.appId), ownedDlcOf(game), detectFlat(game.appId, listOf(apk)), apk)
            },
            patch = { input, output, told ->
                // The files still coming down have their size but not their room yet: what they will take is not to be spent on the patch.
                val stillToCome = (installBytes - DownloadFigure.allocatedBytes(directory, setOf(PATCHED_DIR, ".DepotDownloader"))).coerceAtLeast(0)
                check(stillToCome + SpaceNeeds.toPatch(input.length()) <= directory.usableSpace) { "no room to patch early" }
                events.note(game.appId, "patching ${input.name} while the rest of the game downloads")
                patchLock.withLock { patcher.patch(input, output, told) }
            },
        )
        job.invokeOnCompletion { scope.launch { early.close() } }
        return early
    }

    // Looking whether a job runs and registering the new one must not be separated: two callers at once (the resume at start and the one when a
    // window is shown again) would both find none and download the same game twice into the same folder.
    private fun installUnlocked(game: Game, dlc: Set<Int>?, realign: ApkRealign?, disguised: Boolean = false) {
        if (jobs[game.appId]?.isActive == true) return
        if (gate.updating.value) return fail(game.appId, InstallError.AppUpdating)
        if (auth.offline.value) return fail(game.appId, InstallError.Offline)
        events.note(game.appId, "install requested for ${game.name} (dlc: ${dlc ?: "same as before"})")
        val directory = downloadDirectory(game.appId)
        val chosen = dlc ?: readChosenDlc(directory)
        // What the game declares goes in its download. An extra content that its own app declares (a game that sells its content as DLC) cannot: Steam gives its files only to
        // that app, so it is fetched on its own once the game is installed.
        // An APK put right alone fetches no extra content: it is where it was.
        val separately = if (realign != null) emptyList() else game.androidBuild?.dlc.orEmpty().filter { it.appId in chosen && it.owned && it.depots.any { depot -> depot.declaredBy != null } }
        val depots = game.androidBuild?.depotsFor(chosen).orEmpty().filter { it.declaredBy == null }
        // What the page shows of the extra content from the start: the ones in the game's download first, then the ones fetched one after the other.
        val owned = game.androidBuild?.dlc.orEmpty().filter { it.appId in chosen && it.owned && it.depots.isNotEmpty() }
        extrasPlan.update {
            it + (game.appId to (owned.filter { dlc -> dlc !in separately }.map { dlc -> app.gameport.core.model.ExtraPlanItem(dlc.appId, dlc.name, withGame = true) } +
                separately.map { dlc -> app.gameport.core.model.ExtraPlanItem(dlc.appId, dlc.name, withGame = false) }))
        }
        discardPatchAgainLeftover(game.appId, directory)
        // An APK alone is small: the room for the whole game is not asked for.
        if (realign == null) notEnoughSpace(game.appId, depots)?.let { return fail(game.appId, it) }
        giveDisguise(game, resumed = hasLeftovers(game.appId), disguised)
        directory.mkdirs()
        // The player asks for it: it is not paused nor failed any more.
        File(directory, PAUSED_FILE).delete()
        File(directory, FAILED_FILE).delete()
        writeChosenDlc(directory, chosen)
        keepAlive(start = true)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                // A previous run may have got as far as the patched APK; then nothing is left to fetch.
                var apks = patchedApks(directory).let { patched -> if (patched.isEmpty()) patched else chooseBuild(game.appId, patched) ?: return@launch clearState(game.appId) }
                // The signing certificates of the first original APK, read in the patching loop below and kept to give the game back its original signature at start, so an
                // APK fingerprint check does not fail. When the patched APK is already there (a resumed install), the sidecar written during the earlier try is read back.
                // The sidecar is read from the install work directory, not from `patched/`: a wipe of `patched/` (on the lines below) must not take the certificates with it.
                var captured = OriginalApkSignatures.readSidecar(directory).takeIf { !it.isEmpty() } ?: OriginalApkSignatures.EMPTY
                if (apks.isEmpty()) {
                    // The list of an earlier download says nothing of this one.
                    PlacementPlan.forget(directory)
                    val early = earlyPatchFor(game, directory, realign, depots.sumOf { it.installBytes }, coroutineContext[kotlinx.coroutines.Job]!!)
                    // Only a couple of games download at once, the rest wait their turn: several
                    // at a time would each keep buffers in memory and starve the app.
                    setState(game.appId, InstallState.Queued)
                    downloadSlots.withSlot {
                        if (realign != null) {
                            // Only the APK of the build the files belong to, from the manifests recorded with them; the page shows it like any install.
                            setState(game.appId, InstallState.Downloading(0f, 0L, false))
                            val depotIds = realign.manifests.keys.toList()
                            depotIds.forEachIndexed { index, depotId ->
                                downloader.downloadFiles(game.appId, depotId, realign.manifests.getValue(depotId), directory, { path -> path.endsWith(".apk", ignoreCase = true) }) { fraction ->
                                    setState(game.appId, InstallState.Downloading(((index + fraction) / depotIds.size).coerceIn(0f, MAX_WHILE_DOWNLOADING), 0L, false))
                                }
                            }
                            return@withSlot
                        }
                        // Resuming: the downloader first checks what is already there, which takes a while and announces nothing. Say so from the start.
                        val onDisk = bytesOnDisk(directory)
                        val resuming = onDisk > 0
                        // The size of the files on the disk says nothing about what was downloaded: the downloader reserves each file at its final size.
                        // So a resume starts at 0 and says it is checking; the figure comes from the bytes the check reads, then from the downloader.
                        setState(game.appId, InstallState.Downloading(0f, 0L, resuming))
                        val speed = SpeedMeter()
                        val check = VerifyingDetector(startVerifying = resuming)
                        val verification = VerificationProgress(onDisk)
                        var wentBack = false
                        var wasVerifying = resuming
                        var shownProgress = 0f
                        var reported = false
                        // What the files really take on the device, looked at every few seconds: the downloader's figure is held against it, and the time left follows the figure shown.
                        val totalBytes = depots.sumOf { it.installBytes }
                        val eta = DownloadEta()
                        var allocatedAt = 0L
                        var allocated = 0L
                        var correctedNoted = false
                        var followingDisk = false
                        // The channel the player picked for this game (the normal one unless said otherwise): its Android build is the one fetched.
                        val channel = gameSettings.get(game.appId).channelName
                        if (channel != UpdateChannels.NORMAL) events.note(game.appId, "downloading from the channel $channel")
                        downloader.download(game.appId, depots.map { it.id }, directory, depots.associate { it.id to it.downloadBytes }, branch = channel, onFileReady = early::offer) { progress, received ->
                            val verifying = check.update(received)
                            if (verifying) {
                                // Checking what is on the device: the figure is how far the check has read, not the download.
                                wasVerifying = true
                                setState(game.appId, InstallState.Downloading(verification.fraction(), speed.update(received), true))
                                eta.reset()
                                return@download
                            }
                            if (wasVerifying) {
                                // Downloading begins: its figure starts again from what the downloader says, not from the end of the check.
                                wasVerifying = false
                                reported = false
                                shownProgress = 0f
                                followingDisk = false
                                eta.reset()
                            }
                            if (progress >= 0f) {
                                // 100 % means done: the install moves on when the downloader returns, not before.
                                val claimed = minOf(progress, MAX_WHILE_DOWNLOADING)
                                val seenAt = System.currentTimeMillis()
                                if (seenAt - allocatedAt > ALLOCATED_EVERY_MS) {
                                    allocated = DownloadFigure.allocatedBytes(directory, setOf(PATCHED_DIR, ".DepotDownloader"))
                                    allocatedAt = seenAt
                                }
                                val corrected = DownloadFigure.contradicts(claimed, allocated, totalBytes)
                                val real = if (corrected) minOf(DownloadFigure.fractionOf(allocated, totalBytes), MAX_WHILE_DOWNLOADING) else claimed
                                if (corrected) {
                                    // The downloader claims more than the device holds: what the device holds is shown, even if it is less than what was shown before. From then on
                                    // the figure only moves forward, as the one of the disk does.
                                    if (!correctedNoted) {
                                        correctedNoted = true
                                        events.note(game.appId, "the downloader says ${(claimed * 1000).toInt() / 10.0}% but the files hold ${(real * 1000).toInt() / 10.0}% of ${totalBytes / 1_000_000} MB: shown from the files")
                                    }
                                    reported = true
                                    shownProgress = if (followingDisk) maxOf(shownProgress, real) else real
                                    followingDisk = true
                                } else if (!reported) {
                                    reported = true
                                    shownProgress = real
                                } else {
                                    // A download only moves forward: a figure that goes back (a depot recounting what it has) is not shown. The first
                                    // time it happens it is written down, to find out why.
                                    if (real < shownProgress - BACKWARDS_TOLERANCE && !wentBack) {
                                        wentBack = true
                                        events.note(game.appId, "the progress went back from ${(shownProgress * 1000).toInt() / 10.0}% to ${(real * 1000).toInt() / 10.0}%: not shown")
                                    }
                                    shownProgress = maxOf(shownProgress, real)
                                }
                            }
                            setState(game.appId, InstallState.Downloading(shownProgress, speed.update(received), false, etaSeconds = eta.update(shownProgress)))
                        }
                    }

                    val everything = findApks(directory)
                    if (everything.isEmpty()) {
                        // Nothing installable came down; do not leave gigabytes of it behind.
                        directory.deleteRecursively()
                        return@launch fail(game.appId, InstallError.NoApk)
                    }

                    events.note(game.appId, "download complete: ${everything.joinToString { it.name }}")
                    events.note(game.appId, "the download also holds: ${besidesApks(directory)}")
                    val downloaded = chooseBuild(game.appId, everything) ?: return@launch clearState(game.appId).also { directory.deleteRecursively() }
                    events.note(game.appId, "build chosen: ${downloaded.joinToString { it.name }}")
                    if (realign != null) {
                        // Only an APK of the build the files belong to is of any use: another one would leave the game as it is, or worse.
                        val found = packages.versionNameOfApk(downloaded.first())
                        if (found != realign.version) {
                            events.note(game.appId, "the depot gave build $found, the files belong to build ${realign.version}: nothing is installed")
                            directory.deleteRecursively()
                            return@launch clearState(game.appId)
                        }
                    }
                    // Nothing is patched or installed while the files that go beside the game cannot be placed: a game started without its data only looks broken. The download is kept.
                    if (placementBlockedByAccess(directory, downloaded)) {
                        events.note(game.appId, "the game has files to place and GamePort cannot write their folder: the access to all files is needed, nothing is installed")
                        return@launch fail(game.appId, InstallError.ExpansionStoragePermission)
                    }
                    val account = (auth.authState.value as? AuthState.SignedIn)?.account
                        ?: return@launch fail(game.appId, InstallError.NotSignedIn)
                    // What an earlier try left goes before the room is measured, or it would be counted against this one.
                    patchedDirectory(directory).deleteRecursively()
                    setState(game.appId, InstallState.Patching)
                    // Asked before the room is measured and before the patch lock is taken: a patch made during the download needs neither.
                    val patchedEarly = early.settle(downloaded.singleOrNull())
                    if (!patchedEarly) notEnoughSpaceToPatch(directory, downloaded)?.let { return@launch fail(game.appId, it) }
                    events.note(game.appId, "patching ${downloaded.size} file(s)")
                    // Read before waiting for the lock, so the network is never asked while another game is being patched.
                    val shimFiles = shimAchievements(game.appId)
                    val ownedDlc = ownedDlcOf(game)
                    runCatching { gameDefaults.refreshIfStale(GameDefaults.FOR_A_PATCH_MS) }
                    // A version that holds no VR code is a flat game whatever Steam lists it as: none of the VR patches apply, and it starts in a normal window.
                    val flatByFiles = detectFlat(game.appId, downloaded)
                    // Patching rewrites multi-gigabyte files, so one game at a time.
                    apks = patchLock.withLock { downloaded.map { original ->
                        val patched = File(patchedDirectory(directory), original.name)
                        patched.parentFile?.mkdirs()
                        // Written under another name and renamed when complete, so an interrupted
                        // patch is never mistaken for a finished one.
                        val partial = File(patched.parentFile, original.name + ".part")
                        // The signing certificates of the original APK, read before patching and kept to give back to the game at start (see PackageManagerFacade): only the base
                        // APK carries them, the splits share them. Read once per install, then persisted in a sidecar file so a resumed install still has them.
                        if (captured.certs.isEmpty()) {
                            captured = OriginalApkSignatures.read(original, context.packageManager)
                            if (!captured.isEmpty()) {
                                OriginalApkSignatures.writeSidecar(directory, captured)
                                events.note(game.appId, "the original signing certificate was kept (${captured.certs.size} signer(s), signingInfo " + (captured.signingInfoBytes?.length ?: 0) + " B)")
                            } else {
                                events.note(game.appId, "the original signing certificate could not be read from ${original.name}: an APK fingerprint check will see the re-signed APK")
                            }
                        }
                        if (patchedEarly && early.moveTo(original, partial)) events.note(game.appId, "${original.name} was patched while the game was downloading")
                        else patcher.patch(original, partial, patchContext(game, account, directory, realign, shimFiles, ownedDlc, flatByFiles, original))
                        check(partial.renameTo(patched)) { "Could not finish the patched APK." }
                        // Keep only one copy of a multi-gigabyte game on disk.
                        original.delete()
                        patched
                    } }
                }
                var packageName = packages.packageNameOf(apks.first()) ?: return@launch fail(game.appId, InstallError.UnreadableApk)
                if (!settleDuplicate(game.appId, packageName)) {
                    directory.deleteRecursively()
                    return@launch clearState(game.appId)
                }

                // A game that was left incomplete is already on the device: only its data is placed again.
                // Only when the download is the build on the device: the depot may have moved on, and the files of a newer build under an older APK leave the game waiting for them.
                val leftIncomplete = incomplete.all()[game.appId] == packageName && packages.isInstalled(packageName)
                val installedName = if (leftIncomplete) packages.versionNameOf(packageName) else null
                val downloadedName = if (leftIncomplete) packages.versionNameOfApk(apks.first()) else null
                val alreadyOnDevice = leftIncomplete && RepairBuild.isSame(installedName, downloadedName)
                if (alreadyOnDevice) events.note(game.appId, "$packageName is already on the device, incomplete: only its expansion files are placed again")
                else if (leftIncomplete) events.note(game.appId, "$packageName on the device is build $installedName, the download is build $downloadedName: the game is installed again, not only its expansion files")
                // The build this download holds, read now: the folder no longer has it once the files are placed.
                val downloadedManifests = DownloadedManifests.read(directory)
                setState(game.appId, InstallState.Installing())
                suspend fun handOver() = packages.install(
                    apks,
                    note = { events.note(game.appId, it) },
                    onStep = { step, progress -> setState(game.appId, InstallState.Installing(step, progress)) },
                )
                var installOutcome = if (alreadyOnDevice) PackageGateway.Outcome.Success else handOver()
                if (installOutcome is PackageGateway.Outcome.Conflict && NameConflict.mayRename(conflictFacts(game.appId, packageName, apkOnly = realign != null))) {
                    // The game was refused and is not here: another account of the device holds its name. The APK already patched takes GamePort's own, nothing is downloaded again.
                    // An error that stops this waits for the player: gone on with at the next start, it would open Android's window for the refused name once more.
                    fun waitForThePlayer(error: InstallError) {
                        runCatching { File(directory, FAILED_FILE).createNewFile() }
                        fail(game.appId, error)
                    }
                    val account = (auth.authState.value as? AuthState.SignedIn)?.account ?: return@launch waitForThePlayer(InstallError.NotSignedIn)
                    notEnoughSpaceToPatch(directory, apks)?.let { return@launch waitForThePlayer(it) }
                    val ownName = RenamedPackages.nameFor(game.appId)
                    events.note(game.appId, "$packageName is refused and no copy of it is in sight: the game is installed as $ownName instead")
                    // Written before the patch, so that a GamePort stopped on the way goes on under that name. A later install does not go through the refusal again.
                    keepOwnNameAfterRefusal(game.appId)
                    setState(game.appId, InstallState.Patching)
                    apks = renamePatched(game, account, directory, apks, ownName)
                    packageName = ownName
                    if (!settleDuplicate(game.appId, packageName)) {
                        directory.deleteRecursively()
                        return@launch clearState(game.appId)
                    }
                    setState(game.appId, InstallState.Installing())
                    installOutcome = handOver()
                }
                if (installOutcome is PackageGateway.Outcome.Conflict) events.note(game.appId, "refused and not renamed: ${conflictFacts(game.appId, packageName, apkOnly = realign != null)}")
                if (installOutcome is PackageGateway.Outcome.Conflict && !packages.isInstalled(packageName)) {
                    val way = NameConflict.wayOut(packageName, gameSettings.get(game.appId).packageName, installed = copyOnDevice(game.appId) != null)
                    return@launch fail(game.appId, InstallError.CopyOutOfSight(way))
                }
                when (val outcome = installOutcome) {
                    PackageGateway.Outcome.Success -> {
                        if (!alreadyOnDevice) events.note(game.appId, "installed $packageName")
                        // Not playable yet: the expansion files have to be in place, under the name the game looks for.
                        setState(game.appId, InstallState.Finishing)
                        // Read before the files move: once placed, the download no longer holds them. A try that was cut short or failed left the whole list in the folder, since what
                        // it had already placed is no longer there to be seen. The naming rule reads this list at every later run (see [runObbRule]).
                        val expansionPlan = if (realign != null) null else PlacementPlan.read(directory)
                            ?: ExpansionFiles.planOf(directory, packageName, PATCHED_DIR, originalPackageOf(packageName)).takeIf { it.isNotEmpty() }
                            ?: handoff.stagedNamed(packageName).map { (name, file) -> app.gameport.hook.ObbRule.PlanFile(name, file.length(), null) }
                        val expansionBytes = expansionPlan.orEmpty().sumOf { it.size }
                        // Written before the files move: if GamePort is stopped meanwhile, the game is known to be without its data, and the download is kept and goes on.
                        if (!expansionPlan.isNullOrEmpty()) {
                            PlacementPlan.write(directory, expansionPlan)
                            incomplete.put(game.appId, packageName)
                        }
                        // An APK put right alone has no file to place: the files are where they were.
                        if (realign == null && !placeExpansionFiles(game.appId, directory, packageName)) {
                            // Not installed, not removed: the game is incomplete, its download is kept to place the files again, and the player chooses to try again or to remove it.
                            incomplete.put(game.appId, packageName)
                            // An update that fails leaves the entry of the version it replaced: the game is no longer offered to play, nor followed for updates.
                            installed.remove(game.appId)
                            builds.remove(game.appId)
                            // Neither GamePort nor the game's own folder could take the files. The access to all files is a last resort: offered only now, when
                            // both tries have failed, and only on a device that has a page for it.
                            val offerAccess = !hasAllFilesAccess() && ExpansionStorageAccess.canAsk(context)
                            events.note(game.appId, "the game is incomplete: its expansion files could not be placed, the download is kept" + if (offerAccess) " (access to the storage may help)" else "")
                            return@launch fail(game.appId, if (offerAccess) InstallError.ExpansionStoragePermission else InstallError.ExpansionFiles)
                        }
                        verdicts.forget(game.appId)
                        installed.put(game.appId, packageName)
                        if (realign == null) incomplete.remove(game.appId)
                        // The arguments Steam lists for starting it, kept for when it is started without a connection.
                        scope.launch { launchOptions.refresh(game.appId) }
                        // What this install came from, to recognise a newer build later.
                        // An APK put right alone leaves the record as it is (the files did not change), and does not say the game is up to date with the depot.
                        if (realign == null) {
                            // The capture may be empty on a resumed install that did not read a fresh original APK: keep the certificates the previous build record already held.
                            val previous = builds.get(game.appId)
                            val keptCerts = captured.certs.takeIf { it.isNotEmpty() } ?: previous?.originalSigningCerts
                            val keptSigningInfo = captured.signingInfoBytes ?: previous?.originalSigningInfoBytes
                            builds.put(game.appId, InstalledBuild(manifests = depots.associate { it.id to (downloadedManifests[it.id] ?: it.manifestId) }, dlc = chosen - separately.map { it.appId }.toSet(), expansionBytes = expansionBytes, expansionPlan = expansionPlan?.map { it.encode() }, expansionPlanSource = expansionPlan?.let { InstalledBuild.PLAN_FROM_INSTALL }, originalSigningCerts = keptCerts, originalSigningInfoBytes = keptSigningInfo))
                            updates.markCurrent(game.appId)
                        } else {
                            events.note(game.appId, "the APK of build ${realign.version} is installed: the game and its expansion files are of the same build")
                            // An APK put right re-downloads the original APK: the certificates are captured here too, so a game installed before they were kept is still repaired, as
                            // long as it goes through this path. Only the fields that were missing are filled, the rest of the build record is left as it is.
                            if (!captured.isEmpty()) builds.get(game.appId)?.let { existing ->
                                if (existing.originalSigningCerts == null || existing.originalSigningInfoBytes == null) {
                                    builds.put(game.appId, existing.copy(
                                        originalSigningCerts = existing.originalSigningCerts ?: captured.certs.takeIf { it.isNotEmpty() },
                                        originalSigningInfoBytes = existing.originalSigningInfoBytes ?: captured.signingInfoBytes,
                                    ))
                                }
                            }
                            // A realign that was a signature repair: the prefs are marked so the download is not tried again at every start. Marked even when the capture was
                            // empty (an APK that could not be read): without this, the game would be re-downloaded each time with no hope of succeeding.
                            if (game.appId in SignatureSensitiveGames.APP_IDS) markSignatureRepairDone(game.appId, realign.version)
                        }
                        // The game is ready: Play shows now. Clearing the work folder (possibly gigabytes) is not waited for.
                        if (separately.isEmpty()) clearState(game.appId) else installingExtra.add(game.appId)
                        // Renamed first: whatever happens during the deletion, what is left is known to be of no use and goes at the next start.
                        val finished = leftoverFolder(game.appId)
                        (if (directory.renameTo(finished)) finished else directory).deleteRecursively()
                        // The extra content chosen with the game that its own app declares, one after the other, in the same place as the install: the game is offered to play only
                        // when it is all in place. One that fails does not stop the others; its message waits in the game's settings.
                        if (separately.isNotEmpty()) {
                            try {
                                separately.forEachIndexed { index, content -> fetchDlc(game, content, packageName, step = index + 1 to separately.size) }
                            } finally {
                                installingExtra.remove(game.appId)
                                clearState(game.appId)
                            }
                        }
                    }
                    // The player closed Android's window: nothing was installed. The card stays where it was, waiting for that confirmation, so the page offers to bring it back.
                    PackageGateway.Outcome.Cancelled -> setState(game.appId, InstallState.Installing(app.gameport.core.model.InstallStep.AWAITING_CONFIRMATION, 1f))
                    is PackageGateway.Outcome.Conflict -> fail(game.appId, InstallError.VersionConflict)
                    is PackageGateway.Outcome.Failure -> fail(game.appId, InstallError.Other(outcome.reason))
                }
            } catch (e: CancellationException) {
                // A pause keeps what was downloaded; a cancel throws it away.
                if (paused.remove(game.appId)) {
                    clearState(game.appId)
                    throw e
                }
                directory.deleteRecursively()
                clearState(game.appId)
                throw e
            } catch (e: Exception) {
                events.failure(game.appId, "install", e)
                fail(game.appId, InstallError.Other(e.message))
            }
        }
        job.invokeOnCompletion {
            keepAlive(start = false)
            // The package changes seen during the work were left alone (see [alignAllObbVersions]): an APK put right alone, or files placed again by a later try, are
            // named now. A game still without its data is left as it is.
            scope.launch { if (!isBusy(game.appId) && game.appId !in incomplete.all()) installed.all()[game.appId]?.let(::alignObbVersion) }
        }
        jobs[game.appId] = job
        job.start()
    }

    /** Android refused the game's own name on this device: GamePort's is the game's choice from now on, and the refusal is remembered. */
    private fun keepOwnNameAfterRefusal(appId: Int) {
        gameSettings.set(appId, gameSettings.get(appId).copy(packageName = PackageNameMode.ON))
        refusedNamePrefs.edit().putBoolean(appId.toString(), true).apply()
    }

    private fun conflictFacts(appId: Int, refused: String, apkOnly: Boolean) = NameConflict.Facts(
        refused = refused,
        mode = gameSettings.get(appId).packageName,
        recordedHere = copyOnDevice(appId) != null,
        seen = packages.isInstalled(refused),
        known = runCatching { context.packageManager.getPackageInfo(refused, android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES) }.isSuccess,
        apkOnly = apkOnly,
    )

    /** Patches the patched APKs of a download once more so that they carry [name], and returns them. */
    private suspend fun renamePatched(game: Game, account: app.gameport.core.model.SteamAccount, directory: File, apks: List<File>, name: String): List<File> {
        val shimFiles = shimAchievements(game.appId)
        val ownedDlc = ownedDlcOf(game)
        runCatching { gameDefaults.refreshIfStale(GameDefaults.FOR_A_PATCH_MS) }
        val flat = detectFlat(game.appId, apks)
        // Both folders are beside the downloads, under names that are cleaned at the next start when GamePort is stopped meanwhile.
        val work = File(downloadsRoot(), "$EARLY_PREFIX${game.appId}-${System.nanoTime()}")
        return patchLock.withLock {
            NameConflict.replaceAll(patchedDirectory(directory), apks, work, leftoverFolder(game.appId)) { input, output ->
                patcher.patch(input, output, patchContext(game, account, directory, null, shimFiles, ownedDlc, flat, input).copy(renamedPackage = name, restorePackageName = false))
            }
        }
    }

    /**
     * True, once for a download, when its install is one Android refused for a name nothing here holds, left by a GamePort that had no way out of it: it goes on by itself, and ends
     * under GamePort's own name if it is refused again.
     */
    private fun leavesRefusedName(appId: Int, directory: File): Boolean {
        val failed = File(directory, FAILED_FILE).exists()
        val retried = File(directory, CONFLICT_RETRIED_FILE).exists()
        if (!failed || retried || jobs[appId]?.isActive == true) return false
        val refused = patchedApks(directory).firstOrNull()?.let(packages::packageNameOf) ?: return false
        return NameConflict.goesOnByItself(conflictFacts(appId, refused, apkOnly = false), failed, retried, events.lastMessageOf(appId, FAILURE_NOTE))
    }

    /** Installs Steam's newer build of an installed game over it, with the DLC it was installed with. Saves stay. */
    fun update(game: Game) {
        if (isGone(game)) return
        // The marker goes in before the work starts: if GamePort stops meanwhile, the update is told apart from the leftovers of something else. Both at once: the removal of
        // the leftovers must not come between the two (see [removeLeftovers]).
        synchronized(jobs) {
            runCatching { downloadDirectory(game.appId).apply { mkdirs() }.let { File(it, UPDATE_FILE).createNewFile() } }
            install(game, builds.get(game.appId)?.dlc.orEmpty())
        }
    }

    private val gameRunHeld = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastLaunchAt = -LAUNCH_HOLD_MS
    private val LAUNCH_HOLD_MS get() = 90_000L

    /**
     * Keeps GamePort awake (a foreground service, with its notification) while a game runs: a game asks it for its Steam tickets, and a headset puts an app that is not in front to sleep, so
     * a ticket can wait long enough for the game to give up. Only a change of state starts or stops the service.
     */
    fun holdForRunningGame(on: Boolean) {
        // Started while GamePort is in front (the player pressed Play): a foreground service cannot be started from the background, and the game's first word to GamePort comes a few
        // seconds later. It is not stopped for a minute and a half after the start for the same reason.
        if (!on && android.os.SystemClock.elapsedRealtime() - lastLaunchAt < LAUNCH_HOLD_MS) return
        if (gameRunHeld.getAndSet(on) == on) return
        val intent = Intent(context, GameRunForegroundService::class.java)
        if (on) {
            // A start that Android refuses (GamePort in the background) leaves nothing running: the flag is taken back so that the next look tries again.
            runCatching { ContextCompat.startForegroundService(context, intent) }.onFailure { gameRunHeld.set(false) }
        } else {
            intent.action = GameRunForegroundService.ACTION_STOP
            runCatching { ContextCompat.startForegroundService(context, intent) }.onFailure { context.stopService(intent) }
        }
    }

    private fun keepAlive(start: Boolean) = if (start) foreground.begin() else foreground.end()

    /** When the game was last installed or updated on this device, in milliseconds, or null if it is not installed. */
    fun installedAt(appId: Int): Long? = installed.all()[appId]?.let(packages::lastUpdateTimeOf)

    /** What is being done with the extra content of the game now, or what went wrong with the last try; null when nothing. */
    fun observeDlcWork(appId: Int): Flow<app.gameport.core.model.DlcWork?> = dlcWork.map { it[appId] }.distinctUntilChanged()

    /** The extra content of the game that is on the device, and among it the ones that can be taken off alone. Follows the work on the extra content. */
    fun observeInstalledDlc(appId: Int): Flow<Pair<Set<Int>, Set<Int>>> = dlcWork.map {
        val build = builds.get(appId)
        val folder = installedPackage(appId)?.let(::obbFolder)
        // Counted as installed when the record says so and, where it holds the list of files, every one of them is still there.
        val present = build?.dlc.orEmpty().filter { id -> folder == null || build?.dlcFiles?.get(id)?.all { File(folder, it).exists() } != false }.toSet()
        present to present
    }.distinctUntilChanged()

    /** Dismisses the error of the last try on an extra content. */
    fun clearDlcError(appId: Int) = dlcWork.update { work -> if (work[appId]?.error != null) work - appId else work }

    private fun dlcDirectory(appId: Int, dlcAppId: Int): File = File(downloadsRoot().parentFile ?: context.filesDir, "$DLC_DOWNLOADS/$appId-$dlcAppId")

    private fun dlcError(appId: Int, dlcAppId: Int, message: String) {
        events.note(appId, "extra content $dlcAppId: $message")
        dlcWork.update { it + (appId to app.gameport.core.model.DlcWork(dlcAppId, error = message)) }
    }

    /**
     * Adds an extra content the account has to the installed game: its depots are downloaded alone, its files placed with the game's expansion files (see [ExpansionFiles]),
     * and the paths kept. The game itself is not touched, nor installed again.
     */
    fun installDlc(game: Game, dlcAppId: Int) = synchronized(jobs) {
        if (jobs[game.appId]?.isActive == true || dlcWork.value[game.appId]?.error == null && dlcWork.value.containsKey(game.appId)) return@synchronized
        val packageName = installedPackage(game.appId) ?: return@synchronized
        val content = game.androidBuild?.dlc?.firstOrNull { it.appId == dlcAppId && it.owned && it.depots.isNotEmpty() } ?: return@synchronized
        keepAlive(start = true)
        val job = scope.launch(start = CoroutineStart.LAZY) { fetchDlc(game, content, packageName) }
        job.invokeOnCompletion { keepAlive(start = false) }
        jobs[game.appId] = job
        job.start()
    }

    /**
     * Downloads the depots of an extra content alone, places their files, and records them on the build of the game (the extra content it is, and the manifests of its
     * depots, for the tracking of its updates). Tells its progress and its failure through [dlcWork]; true when it is in place.
     */
    private suspend fun fetchDlc(game: Game, content: app.gameport.core.model.DlcContent, packageName: String, step: Pair<Int, Int>? = null): Boolean {
        val dlcAppId = content.appId
        if (auth.offline.value) return false.also { dlcError(game.appId, dlcAppId, "offline") }
        val directory = dlcDirectory(game.appId, dlcAppId)
        val space = SpaceNeeds.toInstall(content.installBytes, 0L)
        directory.mkdirs()
        if (directory.usableSpace < space) {
            directory.deleteRecursively()
            return false.also { dlcError(game.appId, dlcAppId, "not enough space: ${space / 1_000_000} MB needed, ${directory.usableSpace / 1_000_000} MB free") }
        }
        events.note(game.appId, "extra content ${content.name} ($dlcAppId) requested: ${content.depots.size} depot(s) declared by app ${content.depots.first().declaredBy ?: game.appId}, ${content.installBytes / 1_000_000} MB")
        dlcWork.update { it + (game.appId to app.gameport.core.model.DlcWork(dlcAppId)) }
        // Part of the install of the game: the install's own place tells it.
        step?.let { setState(game.appId, InstallState.ExtraContent(content.name, it.first, it.second, 0f)) }
        return try {
            downloadSlots.withSlot {
                // Steam gives a depot's key, and its files, to the app that declares it: the DLC app for a game that sells its content as DLC, else the game.
                downloader.download(content.depots.first().declaredBy ?: game.appId, content.depots.map { it.id }, directory, content.depots.associate { it.id to it.downloadBytes }) { progress, _ ->
                    if (progress >= 0f) {
                        dlcWork.update { it + (game.appId to app.gameport.core.model.DlcWork(dlcAppId, progress = minOf(progress, 0.99f))) }
                        step?.let { setState(game.appId, InstallState.ExtraContent(content.name, it.first, it.second, minOf(progress, 0.99f))) }
                    }
                }
            }
            val problems = mutableListOf<String>()
            val target = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")
            val placed = withContext(Dispatchers.IO) { ExpansionFiles.place(directory, target, packageName, skipped = PATCHED_DIR, problems = problems, replaceOlder = false, original = originalPackageOf(packageName)) }
            if (problems.isNotEmpty() || placed.isEmpty()) {
                val reason = if (problems.isNotEmpty()) problems.take(MAX_PLACED_LISTED).joinToString("; ") else "the download holds no file to place (${besidesApks(directory)})"
                dlcError(game.appId, dlcAppId, "could not be placed: $reason")
                false
            } else {
                alignObbVersion(packageName)
                val build = builds.get(game.appId)
                if (build != null) {
                    builds.put(game.appId, build.copy(dlc = build.dlc + dlcAppId, dlcFiles = build.dlcFiles + (dlcAppId to placed)))
                }
                events.note(game.appId, "extra content ${content.name} ($dlcAppId) placed in Android/obb/$packageName: ${placed.take(MAX_PLACED_LISTED).joinToString()}${if (placed.size > MAX_PLACED_LISTED) " and ${placed.size - MAX_PLACED_LISTED} more" else ""}")
                dlcWork.update { it - game.appId }
                true
            }
        } catch (e: CancellationException) {
            dlcWork.update { it - game.appId }
            throw e
        } catch (e: Exception) {
            events.failure(game.appId, "extra content $dlcAppId", e)
            dlcError(game.appId, dlcAppId, e.message ?: e.javaClass.simpleName)
            false
        } finally {
            directory.deleteRecursively()
        }
    }

    /**
     * Takes an extra content off the installed game, whichever way it came: added from the game's settings (GamePort kept the paths it placed) or installed with the game (its
     * files are found in the list Steam publishes for its depots). Nothing is deleted that another depot of the game also holds, or that is not the size Steam says; if
     * Steam's lists cannot be read, nothing is deleted at all.
     */
    fun removeDlc(game: Game, dlcAppId: Int) {
        val packageName = installedPackage(game.appId) ?: return
        val build = builds.get(game.appId) ?: return
        val content = game.androidBuild?.dlc?.firstOrNull { it.appId == dlcAppId } ?: return
        if (dlcWork.value.containsKey(game.appId)) return
        dlcWork.update { it + (game.appId to app.gameport.core.model.DlcWork(dlcAppId, removing = true)) }
        scope.launch(Dispatchers.IO) {
            try {
                val target = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")
                val planned: List<DlcRemoval.Planned> = build.dlcFiles[dlcAppId]?.map { DlcRemoval.Planned(it, -1L) }
                    ?: plannedFromSteam(game, build, content, packageName)
                    ?: return@launch dlcError(game.appId, dlcAppId, "Steam's list of files could not be read: nothing was removed")
                var removed = 0
                var absent = 0
                val different = mutableListOf<String>()
                val failed = mutableListOf<String>()
                for (file in planned) {
                    val onDisk = File(target, file.relativePath)
                    when {
                        !onDisk.exists() -> absent++
                        !onDisk.isFile -> Unit
                        file.size >= 0 && onDisk.length() != file.size -> different += file.relativePath
                        onDisk.delete() -> removed++
                        else -> failed += file.relativePath
                    }
                }
                // The folders the files leave empty go too, from the deepest; the game's own folders keep their files, so they stay.
                planned.map { File(target, it.relativePath).parentFile }.distinct().sortedByDescending { it?.path?.length ?: 0 }.forEach { folder ->
                    if (folder != null && folder != target && folder.list()?.isEmpty() == true) folder.delete()
                }
                events.note(game.appId, "extra content ${content.name} ($dlcAppId) taken off: $removed file(s) removed, $absent already absent, ${different.size} left (not the size Steam says), ${failed.size} not removable")
                if (failed.isNotEmpty() || different.isNotEmpty()) {
                    return@launch dlcError(game.appId, dlcAppId, "${failed.size + different.size} file(s) were left: " + (failed + different).take(MAX_PLACED_LISTED).joinToString())
                }
                val depotIds = content.depots.map { it.id }.toSet()
                builds.get(game.appId)?.let { current ->
                    builds.put(game.appId, current.copy(dlc = current.dlc - dlcAppId, dlcFiles = current.dlcFiles - dlcAppId, manifests = current.manifests - depotIds))
                }
                dlcWork.update { it - game.appId }
            } catch (e: Exception) {
                events.failure(game.appId, "removing extra content $dlcAppId", e)
                dlcError(game.appId, dlcAppId, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * The files of an extra content installed with the game, from Steam's lists: those of its depots, less what the depots that stay hold (the game's, and the other extra
     * content's) and the files placed by the extra content added from the settings. Null when a list cannot be read, so that nothing is deleted on a guess.
     */
    private suspend fun plannedFromSteam(game: Game, build: InstalledBuild, content: app.gameport.core.model.DlcContent, packageName: String): List<DlcRemoval.Planned>? {
        val own = content.depots.map { it.id }.toSet()
        val declaring = game.androidBuild?.dlc.orEmpty().flatMap { it.depots }.associate { it.id to (it.declaredBy ?: game.appId) }
        val dlcFiles = content.depots.flatMap { depot ->
            downloader.manifestFiles(depot.declaredBy ?: game.appId, depot.id, build.manifests[depot.id] ?: depot.manifestId) ?: return null
        }
        val kept = build.manifests.filterKeys { it !in own }.flatMap { (depotId, manifestId) ->
            downloader.manifestFiles(declaring[depotId] ?: game.appId, depotId, manifestId) ?: return null
        }.map { it.first }
        val keptPlaced = build.dlcFiles.filterKeys { it != content.appId }.values.flatten()
        return DlcRemoval.plan(dlcFiles, kept, keptPlaced, packageName, originalPackageOf(packageName))
    }

    /** The Android package of the game if it is installed on this device. */
    /** The installed game is an Unreal one: the engine that keeps shader caches in the game's folder. */
    fun isUnrealGame(appId: Int): Boolean = installedPackage(appId)?.let(packages::isUnreal) == true

    fun installedPackage(appId: Int): String? = if (appId in installingExtra) null else installed.all()[appId]?.takeIf(packages::isInstalled)

    /**
     * The package name this game must be installed under, or null to keep the one its APK declares: the player's choice for it, or the automatic rule of the
     * headset it is on (see [RenamedPackages] — the headsets whose store refuses a re-signed game give the game a name of GamePort's own by themselves).
     */
    fun renamedPackageFor(appId: Int): String? {
        val mode = gameSettings.get(appId).packageName
        val installedNow = installedPackage(appId)
        // The disguise the general setting gave the game goes with the name of GamePort's own, like the one chosen for a game.
        if (mode == PackageNameMode.AUTO && packages.storeDisguise && StoreDisguise.givenHolds(gameSettings.disguiseGiven(appId), gameSettings.get(appId), copyOnDevice(appId))) return RenamedPackages.nameFor(appId)
        // Automatic decides for a game that is not on the device yet. One that is already there is left as it is, whichever name it carries: a game that works is never
        // moved by a patch that runs by itself, and one that does not start is moved by the player's own choice (its page offers it).
        // A game disguised for its store (GamePort's name and logo) is also under a name of GamePort's own, as the card of a blocked game does it: one that carries the disguise but still its own name is moved.
        if (mode == PackageNameMode.AUTO && installedNow != null && gameSettings.get(appId).picoDisguise == WorkaroundMode.ON && packages.storeDisguise && packages.originalPackageOf(installedNow) == null) return RenamedPackages.nameFor(appId)
        if (mode == PackageNameMode.AUTO && installedNow != null) return installedNow.takeIf { packages.originalPackageOf(it) != null }
        return RenamedPackages.chosen(mode, appId, VrPlatforms.refusesReSignedGames(packages.vrFamily))
    }

    /** True when this system can be got round with GamePort's name and logo (a Pico, a Quest from Horizon OS 2.10). */
    val storeDisguiseAvailable: Boolean get() = packages.storeDisguise

    /** True when the copy of the game installed now carries GamePort's name or logo. */
    fun carriesStoreDisguise(packageName: String): Boolean = packages.carriesStoreDisguise(packageName)

    /** The name the game has on this device, whether it is complete or was left without its data; null when it is not there. */
    private fun copyOnDevice(appId: Int): String? =
        (installed.all()[appId] ?: incomplete.all()[appId])?.takeIf(packages::isInstalled) ?: incomplete.all()[appId]?.takeIf(packages::isInstalled)

    /** Whether the game carries the disguise for the store of this device at its next patch (see [StoreDisguise]). */
    private fun disguiseInForce(appId: Int): Boolean =
        StoreDisguise.inForce(packages.storeDisguise, gameSettings.disguiseGiven(appId), gameSettings.get(appId), copyOnDevice(appId))

    /**
     * Writes down whether the general setting gives the disguise to the game about to be installed. Nothing changes for a game that is on the device: an update, a repair or a patch
     * goes by what was written when it was installed. An install that goes on ([resumed]) keeps what it began with.
     */
    private fun giveDisguise(game: Game, resumed: Boolean, disguised: Boolean) {
        if (copyOnDevice(game.appId) != null) return
        // Already patched, and only left to install: what it carries is settled.
        if (patchedApks(downloadDirectory(game.appId)).isNotEmpty()) return
        val given = StoreDisguise.givenAtInstall(packages.storeDisguise, userSettings.alwaysDisguise.value, gameSettings.get(game.appId), there = false, isVr = game.androidBuild?.isVr)
        gameSettings.setDisguiseGiven(game.appId, given || disguised || (resumed && gameSettings.disguiseGiven(game.appId)))
    }

    /**
     * Takes the disguise back from a game about to be patched for its install, when its files tell what was not known before the download: it is a flat game, or a copy of it that this
     * GamePort installed is on the device without being recorded. That copy is installed over, as it always was, and keeps its saves.
     */
    private fun settleGivenDisguise(appId: Int, apk: File, flat: Boolean) {
        if (!gameSettings.disguiseGiven(appId) || copyOnDevice(appId) != null) return
        val own = packages.packageNameOf(apk)
        val unrecorded = own != null && packages.isInstalled(own) && packages.ownerOf(own) == context.packageName && installed.all().none { it.value == own }
        if (!flat && !unrecorded) return
        events.note(appId, if (flat) "a flat game: the general setting does not disguise it" else "$own is on the device already: it is installed over, under its own name")
        gameSettings.setDisguiseGiven(appId, false)
    }

    /** What the page of the game tells of the disguise. A game that is not on the device is told what its install would give it. */
    fun observeDisguise(appId: Int): Flow<DisguiseState> =
        combine(gameSettings.observe(appId), userSettings.alwaysDisguise, packages.packageChanges(), operations.map { it[appId]?.javaClass }.distinctUntilChanged()) { settings, always, _, _ ->
            disguiseStateOf(appId, settings, always)
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** The same, once: a report says it. */
    fun disguiseState(appId: Int): DisguiseState = disguiseStateOf(appId, gameSettings.get(appId), userSettings.alwaysDisguise.value)

    private fun disguiseStateOf(appId: Int, settings: app.gameport.core.model.GameSettings, always: Boolean): DisguiseState {
        val toCome = copyOnDevice(appId) == null && StoreDisguise.givenAtInstall(packages.storeDisguise, always, settings, there = false, isVr = null)
        val on = disguiseInForce(appId) || toCome
        return DisguiseState(on = on, byGeneral = on && settings.picoDisguise == WorkaroundMode.AUTO, keptOff = !on && packages.storeDisguise && always && StoreDisguise.refused(settings))
    }

    /** The copy on the device has all of the disguise: the name of GamePort's own, and GamePort in its name or on its icon. */
    private fun wearsDisguise(appId: Int): Boolean {
        val name = RenamedPackages.nameFor(appId)
        return copyOnDevice(appId) == name && packages.carriesStoreDisguise(name)
    }

    /**
     * The installed games the player may have disguised all at once: not the ones that are already, the ones they said no for, the flat ones, the ones with no licence any more, the
     * ones another GamePort installed or whose patch was taken off, nor the ones left without their data. A game whose original certificate is still to be read is put right first
     * (see [repairMissingSignatures]).
     */
    fun observeGamesToDisguise(): Flow<List<Int>> =
        if (!packages.storeDisguise) kotlinx.coroutines.flow.flowOf(emptyList())
        else combine(packages.packageChanges(), gameSettings.observeChanges(), library.observeLibrary()) { _, _, loaded -> loaded.games.filter(::canBeDisguised).map { it.appId } }
            .distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun canBeDisguised(game: Game): Boolean {
        val appId = game.appId
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled) ?: return false
        if (isGone(game) || appId in incomplete.all() || belongsToOtherGamePort(packageName)) return false
        if (appId in SignatureSensitiveGames.APP_IDS && builds.get(appId)?.originalSigningCerts == null) return false
        val patch = packages.metaDataInt(packageName, PatchVersionPatch.META_KEY) ?: 0
        return StoreDisguise.movable(
            available = packages.storeDisguise,
            settings = gameSettings.get(appId),
            worn = disguiseInForce(appId) && wearsDisguise(appId),
            patched = patch > 0 && patch != PatchVersionPatch.REMOVED,
            isVr = if (flatByContent.isFlat(appId)) false else game.androidBuild?.isVr,
        )
    }

    /**
     * The name a game that did not start may be installed again under, which the card on its page offers: its name of GamePort's own, or null when the player chose to keep
     * the game's own. It does not depend on what is installed now, unlike [renamedPackageFor], which leaves a game that is there alone.
     */
    fun offeredRenamedPackage(appId: Int): String? =
        if (gameSettings.get(appId).packageName == PackageNameMode.OFF) null else RenamedPackages.nameFor(appId)

    /**
     * True when the installed game declares the Quests it is made for (its own list, or the one GamePort added): a Quest then offers it the frame rates of the current ones.
     * A game that does not is run in compatibility mode, and a frame rate asked for is refused.
     */
    fun declaresSupportedDevices(appId: Int): Boolean =
        installedPackage(appId)?.let { packages.metaDataString(it, app.gameport.core.patch.patches.MetaSupportedDevicesPatch.NAME) != null } == true

    /** True when GamePort added that declaration (it leaves a mark): patching the game again with the choice off takes it away. */
    fun carriesSupportedDevicesMark(appId: Int): Boolean =
        installedPackage(appId)?.let { packages.metaDataString(it, app.gameport.core.patch.patches.MetaSupportedDevicesPatch.MARK) != null } == true

    /** The name the game is installed under, whether or not GamePort chose it. */
    fun installPackageFor(appId: Int): String? = renamedPackageFor(appId) ?: installedPackage(appId)

    /**
     * True when the game must be put back under the name its APK came with: the player chose to keep the game's own name, and the copy on the device carries one
     * GamePort gave it ([RenamedPackages]).
     */
    fun restorePackageNameFor(appId: Int): Boolean {
        if (gameSettings.get(appId).packageName != PackageNameMode.OFF) return false
        val installed = installedPackage(appId) ?: return false
        return packages.originalPackageOf(installed) != null
    }

    /** True when the game is installed under a name GamePort chose for it. */
    fun isRenamed(appId: Int): Boolean {
        val packageName = installedPackage(appId) ?: return false
        return packageName == renamedPackageFor(appId)
    }

    /**
     * True when the game is on the device under a name that is not the one it must have now: it has to be installed again for it to start here
     * (see [RenamedPackages]).
     */
    fun observeRenameNeeded(appId: Int): Flow<Boolean> = packages.packageChanges().map { needsRename(appId) }

    /**
     * True when the game is on the device under a name that is not the one it must have now: it has to be installed again for it to start here
     * (see [RenamedPackages]).
     */
    fun needsRename(appId: Int): Boolean {
        val packageName = installedPackage(appId) ?: return false
        // No name wanted means the game's own: a copy that carries one GamePort gave it has to go back.
        val wanted = renamedPackageFor(appId) ?: return packages.originalPackageOf(packageName) != null
        return wanted != packageName
    }

    /** True when the installed game was patched by an older patcher than this GamePort has. */
    fun observePatchOutdated(appId: Int): Flow<Boolean> =
        packages.packageChanges().map { isPatchOutdated(appId) }

    /** Installed games whose patch is older than this GamePort's: they get an attention badge. */
    fun observeOutdatedPatches(): Flow<Set<Int>> =
        kotlinx.coroutines.flow.combine(
            packages.packageChanges().map { installed.all().keys.filter(::isPatchOutdated).toSet() },
            // A game with no licence any more is not offered a patch. Until the library says something, nothing is left out.
            library.observeLibrary().map { loaded -> loaded.gone.map { it.appId }.toSet() }.onStart { emit(emptySet()) }.distinctUntilChanged(),
        ) { behind, gone -> behind - gone }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private val _patchAll = MutableStateFlow<app.gameport.core.model.PatchAllState?>(null)
    private var patchAllJob: Job? = null

    /** Where "patch all" stands, null when none has run. */
    val patchAll: StateFlow<app.gameport.core.model.PatchAllState?> = _patchAll.asStateFlow()

    /**
     * Patches [appIds] again, one after the other: they rewrite whole games and Android installs one at a time, and the player may be asked
     * to confirm each update. A game that fails (no room, refused update) is noted and the others go on. Games that are not outdated
     * any more are skipped. The games Android updates without asking go first (see [PatchAllOrder]), so the run does not wait on a
     * confirmation while some games could already be done.
     */
    fun repatchAll(requested: List<Int>) {
        if (patchAllJob?.isActive == true) return
        val appIds = PatchAllOrder.silentFirst(requested) { appId -> installed.all()[appId]?.let(packages::updatesWithoutConfirmation) == true }
        _patchAll.value = app.gameport.core.model.PatchAllState(total = appIds.size, done = 0, current = null, failed = emptyList(), finished = appIds.isEmpty(), ids = appIds)
        patchAllJob = scope.launch {
            val failed = mutableListOf<Int>()
            var done = 0
            try {
                for ((index, appId) in appIds.withIndex()) {
                    done = index
                    _patchAll.value = app.gameport.core.model.PatchAllState(appIds.size, index, appId, failed.toList(), finished = false, ids = appIds)
                    if (!isPatchOutdated(appId)) continue
                    repatchInRun(appId)
                    jobs[appId]?.join()
                    if (isPatchOutdated(appId)) failed += appId
                }
                done = appIds.size
            } finally {
                // Whether it ended or was stopped, the run is over; the games not reached count as not patched.
                val left = appIds.drop(done).filter(::isPatchOutdated)
                _patchAll.value = app.gameport.core.model.PatchAllState(appIds.size, done, null, (failed + left).distinct(), finished = true, ids = appIds)
            }
        }
    }

    /**
     * Gives the disguise to the installed games [requested], one after the other, in the same run and window as "patch all". Each goes through the usual patch again
     * ([reinstallUnlocked]), more carefully as nobody looks at each: see [GameMove]. A game that cannot be moved keeps its copy as it was, and the others go on.
     */
    fun disguiseAll(requested: List<Int>) {
        if (patchAllJob?.isActive == true || !packages.storeDisguise) return
        fun state(done: Int, current: Int?, failed: List<Int>, finished: Boolean) = app.gameport.core.model.PatchAllState(requested.size, done, current, failed, finished, ids = requested, disguise = true)
        _patchAll.value = state(0, null, emptyList(), finished = requested.isEmpty())
        patchAllJob = scope.launch {
            val failed = mutableListOf<Int>()
            var done = 0
            try {
                for ((index, appId) in requested.withIndex()) {
                    done = index
                    _patchAll.value = state(index, appId, failed.toList(), finished = false)
                    if (disguiseInForce(appId) && wearsDisguise(appId)) continue
                    val packageName = installed.all()[appId]?.takeIf(packages::isInstalled)
                    // Looked at before anything starts: a game that is played, or that something else is being done with, is left alone.
                    if (packageName == null || isBusy(appId) || savesBeforeRemoval.isOpen(packageName) || auth.offline.value || StoreDisguise.refused(gameSettings.get(appId))) {
                        failed += appId
                        continue
                    }
                    synchronized(jobs) { reinstallUnlocked(appId, PatchCatalog.recommended, RUN_CONFIRM_TIMEOUT_MS, disguise = true, unattended = true) }
                    jobs[appId]?.join()
                    if (!wearsDisguise(appId)) {
                        failed += appId
                        // The copy that was there is still there: its page offers to play, not to try an install again.
                        if (operations.value[appId].let { it is InstallState.Failed || it is InstallState.Installing }) clearState(appId)
                    }
                }
                done = requested.size
            } finally {
                val left = requested.drop(done).filterNot(::wearsDisguise)
                _patchAll.value = state(done, null, (failed + left).distinct(), finished = true)
            }
        }
    }

    /** Stops "patch all": the game being patched is stopped too, the ones after it are not started. */
    fun cancelPatchAll() {
        val current = _patchAll.value?.current
        patchAllJob?.cancel()
        current?.let { jobs[it]?.cancel() }
    }

    /** Closes the report of "patch all". */
    fun clearPatchAll() {
        if (patchAllJob?.isActive != true) _patchAll.value = null
    }

    /** Patches [appId] again and waits for it: true when the game is up to date afterwards. */
    suspend fun repatchAndAwait(appId: Int): Boolean {
        if (!isPatchOutdated(appId)) return true
        repatch(appId)
        jobs[appId]?.join()
        return !isPatchOutdated(appId)
    }

    /** The patch number the installed game carries and whether it is the one this GamePort writes; null when the game is not installed, was never patched or had its patch taken off. */
    fun patchStateOf(appId: Int): Pair<Int, Boolean>? {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled) ?: return null
        val version = packages.metaDataInt(packageName, PatchVersionPatch.META_KEY) ?: return null
        if (version <= 0 || version == PatchVersionPatch.REMOVED) return null
        return version to (!PatchVersioning.isOutdated(version, context) && !keepsImmersiveEntry(appId, packageName))
    }

    /** A game found to be flat (see [detectFlat]) that still carries the VR entry an earlier patch gave it: the system opens it as an immersive app, so it is patched again. */
    private fun keepsImmersiveEntry(appId: Int, packageName: String) = flatByContent.isFlat(appId) && packages.declaresImmersiveLauncher(packageName)

    private fun isPatchOutdated(appId: Int): Boolean {
        val packageName = installed.all()[appId]?.takeIf { packages.isInstalled(it) && appId !in incomplete.all() } ?: return false
        val version = packages.metaDataInt(packageName, PatchVersionPatch.META_KEY) ?: 0
        // A player who took the patch off did so on purpose: nothing to update.
        return version != PatchVersionPatch.REMOVED && (PatchVersioning.isOutdated(version, context) || keepsImmersiveEntry(appId, packageName))
    }

    /** The workarounds the installed game asks for by what it ships, without anyone's list (see [app.gameport.core.model.SteamFrameBuild]). */
    fun detectedWorkarounds(appId: Int, family: String?): Set<String> {
        val packageName = installed.all()[appId] ?: return emptySet()
        val info = runCatching { context.packageManager.getApplicationInfo(packageName, 0) }.getOrNull() ?: return emptySet()
        return app.gameport.core.model.SteamFrameBuild.workarounds(listOf(info.sourceDir) + info.splitSourceDirs.orEmpty(), family)
    }

    /** Whether the patch of the installed game can run Valve's Steam client next to the stand-in: one patched before ignores the option. Null when the game is not installed. */
    fun runsSteamDuo(appId: Int): Boolean? {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled) ?: return null
        return packages.metaDataInt(packageName, PatchVersionPatch.META_KEY) != PatchVersionPatch.REMOVED && (packages.metaDataInt(packageName, PatchVersionPatch.META_STEAM_DUO) ?: 0) >= PatchVersionPatch.STEAM_DUO
    }

    fun observeSteamDuo(appId: Int): Flow<Boolean?> = packages.packageChanges().map { runsSteamDuo(appId) }

    /** True while the installed game holds the VR entry [app.gameport.core.patch.patches.VrGameActivityPatch] gives its own activity. */
    fun observeVrGameActivityEntry(appId: Int): Flow<Boolean> = packages.packageChanges().map {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled)
        packageName != null && packages.hasMetaData(packageName, app.gameport.core.patch.patches.VrGameActivityPatch.META_KEY)
    }

    /** True while the installed game holds the stand-in [app.gameport.core.patch.patches.OvrPluginStandInPatch] gave it for Meta's OVRPlugin. */
    fun observeOvrPluginStandIn(appId: Int): Flow<Boolean> = packages.packageChanges().map {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled)
        packageName != null && packages.hasMetaData(packageName, app.gameport.core.patch.patches.OvrPluginStandInPatch.META_KEY)
    }

    /**
     * What the installed game says of Valve's Unreal plugin for the Steam Frame (see [SteamFramePluginState]): read from the marks the patch wrote in the game. A game patched before GamePort
     * looked for the plugin has none, and says [SteamFramePluginState.NONE] until it is patched again.
     */
    fun observeSteamFramePlugin(appId: Int): Flow<SteamFramePluginState> = packages.packageChanges().map { steamFramePluginOf(appId) }

    /** The same, once. The vote asks for it when the player answers. */
    fun steamFramePluginOf(appId: Int): SteamFramePluginState {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled) ?: return SteamFramePluginState.NONE
        // A game the player took GamePort's patch off has nothing to choose: whatever marks an earlier patch left, it says nothing.
        if (packages.metaDataInt(packageName, PatchVersionPatch.META_KEY) == PatchVersionPatch.REMOVED) return SteamFramePluginState.NONE
        return when {
            !packages.hasMetaData(packageName, app.gameport.core.patch.patches.SteamFrameExtensionsPatch.META_PLUGIN) -> SteamFramePluginState.NONE
            packages.hasMetaData(packageName, app.gameport.core.patch.patches.SteamFrameExtensionsPatch.META_OFFERED) -> SteamFramePluginState.OFFERED
            else -> SteamFramePluginState.AVAILABLE
        }
    }

    /** True when the player took GamePort's patch off this installed game. */
    fun observePatchRemoved(appId: Int): Flow<Boolean> = packages.packageChanges().map {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled)
        packageName != null && packages.metaDataInt(packageName, PatchVersionPatch.META_KEY) == PatchVersionPatch.REMOVED
    }

    /**
     * Patches an installed game again with the current patcher and installs the result over it.
     * It starts from the installed APK, so nothing is downloaded and the saves stay where they are.
     */
    fun repatch(appId: Int, disguise: Boolean = false) = reinstall(appId, PatchCatalog.recommended, disguise = disguise)

    /** Patches [appId] again, and says whether a patch really started (a game already being worked on, an update of GamePort, no account, no room: none does). */
    fun repatchStarted(appId: Int): Boolean {
        repatch(appId)
        return synchronized(jobs) { jobs[appId]?.isActive == true }
    }

    private fun repatchInRun(appId: Int) = reinstall(appId, PatchCatalog.recommended, confirmTimeoutMs = RUN_CONFIRM_TIMEOUT_MS)

    /**
     * Takes GamePort's patch off an installed game, from the installed APK as well. The game then
     * knows nothing of the Steam account, the cloud saves or the OpenXR layer.
     */
    fun removePatch(appId: Int) = reinstall(appId, listOf(VrLauncherPatch, GamePortRemovalPatch))

    /**
     * Development: takes GamePort's patch off first, then applies only the named patches, to find
     * which one a game does not get along with.
     */
    fun repatchWith(appId: Int, patchIds: Set<String>, disguise: Boolean = false) = reinstall(
        appId,
        listOf(VrLauncherPatch, GamePortRemovalPatch) +
            PatchCatalog.all.filter { it.id in patchIds && it !== VrLauncherPatch && it !== PatchVersionPatch } +
            PatchVersionPatch,
        disguise = disguise,
    )

    /** Development: patches the game again with everything GamePort gives a game, except the named patches, to tell what the game owes to them. */
    fun repatchWithout(appId: Int, patchIds: Set<String>, disguise: Boolean = false) = reinstall(appId, PatchCatalog.recommended.filter { it.id !in patchIds }, disguise = disguise)

    /**
     * [confirmTimeoutMs], when given, bounds the wait for the player to confirm the update: a game left unconfirmed is given up (and counts as
     * not patched), so the ones after it are not held up by a window nobody answers.
     */
    private fun reinstall(appId: Int, patches: List<ApkPatch>, confirmTimeoutMs: Long? = null, disguise: Boolean = false) =
        synchronized(jobs) { reinstallUnlocked(appId, patches, confirmTimeoutMs, disguise) }

    /** The games whose copy would go with saves that are not known to be on Steam: nothing was installed or removed, and the player decides. */
    val savesQuestions: StateFlow<Map<Int, SavesQuestion>> = _savesQuestions.asStateFlow()

    private fun askAboutSaves(appId: Int, question: SavesQuestion?) = _savesQuestions.update { if (question == null) it - appId else it + (appId to question) }

    /** The player agrees to lose the progress that is only on this device: the install, or the removal of the copy left behind, goes on. */
    fun goOnWithoutSaves(appId: Int) {
        val question = _savesQuestions.value[appId] ?: return
        if (question.oldCopy) return withLeftCopy(appId) { leftCopies.endAgreed(appId, it, question.packageName) }
        val held = heldMoves[appId]
        synchronized(jobs) { reinstallUnlocked(appId, held?.patches ?: PatchCatalog.recommended, null, held?.disguise == true, agreedFor = question.packageName) }
    }

    /** The saves are looked at again: the connection may be back. */
    fun askSavesAgain(appId: Int) {
        val question = _savesQuestions.value[appId] ?: return
        if (question.oldCopy) return lookAtLeftCopy(appId, LeftCopies.Reason.PLAYER)
        val held = heldMoves[appId]
        reinstall(appId, held?.patches ?: PatchCatalog.recommended, disguise = held?.disguise == true)
    }

    /** The games beside which the player chose to leave an older copy: it is looked at again only when they ask ([askAboutLeftCopy]). */
    fun observeKeptCopies(): Flow<Set<Int>> = combine(keptCopies.all, packages.packageChanges()) { kept, _ -> kept.filterValues(packages::isInstalled).keys }.distinctUntilChanged().flowOn(Dispatchers.IO)

    fun askAboutLeftCopy(appId: Int) = lookAtLeftCopy(appId, LeftCopies.Reason.PLAYER)

    /** The player leaves the game as it is. The choice of another name is taken back too, or the next patch would ask the same again. */
    fun leaveCopyAsItIs(appId: Int) {
        val question = _savesQuestions.value[appId] ?: return
        if (question.oldCopy) {
            leftCopyOf(appId)?.takeIf { it == question.packageName }?.let { leftCopies.leave(appId, it) } ?: leftCopies.forget(appId)
            return
        }
        askAboutSaves(appId, null)
        heldMoves.remove(appId)
        val current = installedPackage(appId) ?: return
        gameSettings.set(appId, StoreDisguise.leftAsItIs(gameSettings.get(appId), renamed = packages.originalPackageOf(current) != null, worn = packages.carriesStoreDisguise(current)))
    }

    /**
     * [unattended]: several games are moved at once, with nobody looking at each. [agreedFor]: the copy whose progress, only on this device, the player agreed to lose (see [GameMove]).
     */
    private fun reinstallUnlocked(appId: Int, patches: List<ApkPatch>, confirmTimeoutMs: Long?, disguise: Boolean, unattended: Boolean = false, agreedFor: String? = null) {
        if (jobs[appId]?.isActive == true) return
        // A question about a copy left behind stays: this is about the game's own copy.
        if (_savesQuestions.value[appId]?.oldCopy == false) askAboutSaves(appId, null)
        heldMoves.remove(appId)
        // What is left of its data waits in the folder a patch works in, and deletes: its install goes on first, and brings the new patch or leaves the game to be patched after.
        if (appId in incomplete.all()) return events.note(appId, "re-patch left for later: the game is without some of its data, its install has to go on first")
        if (gate.updating.value) return fail(appId, InstallError.AppUpdating)
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled) ?: return
        events.note(appId, "re-patch requested for $packageName (${patches.joinToString { it.id }})")
        // A game whose APK carries a fingerprint check and whose record has no original signing certificate: re-patching the installed APK reads the re-signed one and the
        // certificate is lost for ever. The original APK is re-downloaded instead, so the certificate is captured and the signature facade can be installed at launch.
        // A placeholder state is set right away so the page does not look silent while the library is read; the job is registered under [appId] so a second click finds it
        // active. Once the game is known, this lookup job gives the install slot back under the [jobs] lock, then calls [installApkOnly] which registers its own job (the lock
        // is reentrant for the next synchronized block, so no second caller can slip in). When the library does not answer in time, the state goes back to Installed without
        // marking a report-worthy failure; [repairMissingSignatures] tries again at the next start. [invokeOnCompletion] clears the placeholder state if the lookup was cancelled
        // before its body ran: without this, Queued would stay for ever.
        if (appId in SignatureSensitiveGames.APP_IDS) {
            val recorded = builds.get(appId)
            if (recorded?.originalSigningCerts == null) {
                val installedName = packages.versionNameOf(packageName)
                val manifests = recorded?.manifests?.takeIf { it.isNotEmpty() }
                if (installedName != null && manifests != null && !auth.offline.value) {
                    events.note(appId, "the game's APK carries a fingerprint check and no original signing certificate was kept: the APK of build $installedName is downloaded again instead of a re-patch, so the certificate is captured")
                    setState(appId, InstallState.Queued)
                    val lookupJob = scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            val game = kotlinx.coroutines.withTimeoutOrNull(RESUME_LOOKUP_MS) { library.observeGame(appId).first() }
                            if (game != null) {
                                synchronized(jobs) {
                                    // Gives the install slot back so [installApkOnly]'s own [installUnlocked] does not find [jobs][appId] active and return at once.
                                    if (jobs[appId] === coroutineContext[kotlinx.coroutines.Job]) jobs.remove(appId)
                                    installApkOnly(game, ApkRealign(manifests, installedName))
                                    // Nothing was started after all: the page does not wait for it.
                                    if (jobs[appId] == null) clearState(appId)
                                }
                            } else {
                                events.note(appId, "the game could not be found in the library in time: the signature repair is tried again at the next start")
                                clearState(appId)
                            }
                        } catch (e: CancellationException) {
                            clearState(appId)
                            throw e
                        } catch (e: Exception) {
                            events.failure(appId, "signature repair lookup", e)
                            fail(appId, InstallError.Other(e.message))
                        }
                    }
                    lookupJob.invokeOnCompletion { cause ->
                        synchronized(jobs) {
                            if (jobs[appId] === lookupJob) {
                                jobs.remove(appId)
                                // The lookup job never ran its body (cancelled before the dispatcher picked it up): the placeholder state would stay on the page for ever.
                                if (cause != null) clearState(appId)
                            }
                        }
                    }
                    jobs[appId] = lookupJob
                    lookupJob.start()
                    return
                }
            }
        }
        val account = (auth.authState.value as? AuthState.SignedIn)?.account ?: return fail(appId, InstallError.NotSignedIn)
        val sources = packages.apkFilesOf(packageName).filter { it.isFile }
        if (sources.isEmpty()) return fail(appId, InstallError.UnreadableApk)
        val directory = downloadDirectory(appId).apply { mkdirs() }
        val needed = sources.sumOf { it.length() }
        if (needed > directory.usableSpace) {
            directory.deleteRecursively()
            return fail(appId, InstallError.NotEnoughSpace(neededBytes = needed, freeBytes = directory.usableSpace))
        }
        keepAlive(start = true)
        // Going back to a name this device refused may be refused again: the copy that works stays until the new one is in.
        val backToRefused = restorePackageNameFor(appId) && refusedNamePrefs.getBoolean(appId.toString(), false)
        val move = GameMove(savesBeforeRemoval, leftCopies, appId, packageName, unattended, agreedFor, mayBeRefused = backToRefused)
        fun stopped(result: GameMove.Result) {
            events.note(appId, "the game is left as it is: " + if (result is GameMove.Result.SavesAtRisk) "its saves are not known to be on Steam (${result.proof})" else "it is open")
            clearState(appId)
            // Several games at once: the window of the run lists the ones left as they were.
            if (unattended || result !is GameMove.Result.SavesAtRisk) return
            heldMoves[appId] = HeldMove(patches, disguise)
            askAboutSaves(appId, SavesQuestion(result.proof, oldCopy = false, packageName))
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                setState(appId, InstallState.Patching)
                // The saves are looked at before the patch when the game is about to change its name: the player is asked at once, and nothing is patched for nothing.
                val nameToCome = GameMove.nameToCome(packageName, packages.originalPackageOf(packageName), if (unattended) RenamedPackages.nameFor(appId) else renamedPackageFor(appId), restorePackageNameFor(appId))
                if (nameToCome != packageName && !move.accepted && patches.any { it.id == PackageRenamePatch.id }) move.stoppedBy()?.let {
                    stopped(it)
                    return@launch
                }
                // Whether the game is VR decides which patches apply (a flat game gets none of the VR ones).
                val game = kotlinx.coroutines.withTimeoutOrNull(3_000) { library.observeGame(appId).first() }
                val flatByFiles = detectFlat(appId, sources, packages.versionCodeOf(packageName) ?: 0L)
                val isVr = if (flatByFiles) false else game?.androidBuild?.isVr?.let { it && packages.isHeadset }
                val shimFiles = shimAchievements(appId)
                val ownedDlc = game?.let { ownedDlcOf(it) }
                runCatching { gameDefaults.refreshIfStale(GameDefaults.FOR_A_PATCH_MS) }
                val patched = patchLock.withLock {
                    patchedDirectory(directory).deleteRecursively()
                    sources.map { original ->
                        val result = File(patchedDirectory(directory), original.name)
                        result.parentFile?.mkdirs()
                        val partial = File(result.parentFile, original.name + ".part")
                        patcher.patch(original, partial, PatchContext(appId, account.steamId, account.displayName, isVr, gameName = game?.name, installedVersionCode = packageName.let(packages::versionCodeOf), keepVersionCode = downloadHasExpansion(directory) || planHasExpansion(appId, packageName) || atOriginalCode(packageName), vrGameActivity = gameSettings.get(appId).openInVr, ovrPluginStandIn = gameSettings.get(appId).ovrPluginStandIn, ovrPluginListed = app.gameport.core.model.OvrPluginStandIn.listed(gameDefaults.list, appId, packages.vrFamily), allowPassthrough = app.gameport.core.model.PassthroughGames.declared(gameSettings.get(appId).passthrough, appId, packages.vrFamily, gameDefaults.list.passthrough), achievementDefinitions = shimFiles.first, achievementsEarned = shimFiles.second, ownedDlc = ownedDlc, missingDlc = game?.let(::missingDlcOf).orEmpty(), familyShared = game?.let(::familySharedOf) == true, hasExpansionFiles = deviceHasExpansion(packageName), deviceFamily = packages.vrFamily, deviceSdk = packages.deviceSdk, metaHighRefresh = gameSettings.get(appId).refreshRate != 0, renamedPackage = if (unattended) RenamedPackages.nameFor(appId) else renamedPackageFor(appId), restorePackageName = restorePackageNameFor(appId), owner = context.packageName, storeDisguise = packages.storeDisguise && (disguise || disguiseInForce(appId)), allFilesAccess = gameSettings.get(appId).allFilesAccess), patches)
                        check(partial.renameTo(result)) { "Could not finish the patched APK." }
                        result
                    }
                }
                setState(appId, InstallState.Installing())
                // The name the patched game carries: the same as the installed one, unless this GamePort installs it under a name of its own now.
                val installName = packages.packageNameOf(patched.first()) ?: packageName
                val renamed = installName != packageName
                if (renamed) events.note(appId, "the game is installed as $installName, to start on this device")
                // Installing over the game can leave its expansion folder empty: the files wait aside, and come back whatever the outcome. Put aside when the turn of the install
                // comes, not while it waits behind another one: the game keeps its files meanwhile.
                suspend fun place(onTurn: () -> Unit): PackageGateway.Outcome {
                    var placedUnder: String? = null
                    return try {
                        packages.install(
                            patched,
                            note = { events.note(appId, it) },
                            confirmTimeoutMs = confirmTimeoutMs,
                            onStep = { step, progress -> setState(appId, InstallState.Installing(step, progress)) },
                            onTurn = {
                                onTurn()
                                stashExpansionFiles(appId, packageName)
                            },
                        ).also { if (it == PackageGateway.Outcome.Success) placedUnder = installName }
                    } finally {
                        // They go back under the name the game has now: the new one only when it really was installed.
                        withContext(NonCancellable) { restoreExpansionFiles(appId, packageName, into = placedUnder ?: packageName) }
                    }.also { events.note(appId, "re-patch install outcome: $it") }
                }
                suspend fun settle(outcome: PackageGateway.Outcome) = when (outcome) {
                    PackageGateway.Outcome.Success -> {
                        alignObbVersion(installName)
                        clearState(appId)
                    }
                    // The player closed Android's window: the patch was not applied. The card stays where it was, waiting for that confirmation, so the page offers to bring it back.
                    PackageGateway.Outcome.Cancelled -> setState(appId, InstallState.Installing(app.gameport.core.model.InstallStep.AWAITING_CONFIRMATION, 1f))
                    is PackageGateway.Outcome.Conflict -> fail(appId, InstallError.VersionConflict)
                    is PackageGateway.Outcome.Failure -> fail(appId, InstallError.Other(outcome.reason))
                }
                if (!renamed) {
                    settle(place {})
                    return@launch
                }
                // Under a new name the old copy goes, and what it kept with it: see [GameMove] for the order.
                val steps = object : GameMove.Steps {
                    override suspend fun removeOldFirst() = removeOldCopyFirst(appId, packageName)

                    override suspend fun install(onTurn: () -> Unit): Boolean {
                        val outcome = place(onTurn)
                        // Never renamed from here: the game is on the device with its saves, and stays as it is.
                        if (outcome is PackageGateway.Outcome.Conflict && !packages.isInstalled(installName)) {
                            // The way back to the game's own name is closed: the copy that stays has GamePort's, and the later updates must go over it, not be refused in turn.
                            val stillThere = packages.isInstalled(packageName)
                            val backToOurs = NameConflict.staysRenamed(packageName, installName)
                            if (backToOurs) {
                                events.note(appId, "$installName is refused: " + (if (stillThere) "the game stays installed as $packageName, and that name" else "$packageName") + " is its choice again")
                                keepOwnNameAfterRefusal(appId)
                            }
                            fail(appId, InstallError.CopyOutOfSight(NameConflict.wayOut(installName, gameSettings.get(appId).packageName, installed = stillThere, movedToOurs = backToOurs)))
                        } else if (outcome != PackageGateway.Outcome.Success) settle(outcome)
                        return outcome == PackageGateway.Outcome.Success
                    }

                    override fun keepDisguise(kept: Boolean): Boolean = gameSettings.disguiseGiven(appId).also { gameSettings.setDisguiseGiven(appId, kept) }

                    override suspend fun recordNewCopy() {
                        // Written down before anything else, so that a removal that never finishes does not leave GamePort on the old copy.
                        installed.put(appId, installName)
                        incomplete.remove(appId)
                        // What was answered about an earlier copy is not about this one.
                        leftCopies.forget(appId)
                        settle(PackageGateway.Outcome.Success)
                    }
                }
                when (val result = move.run(steps)) {
                    GameMove.Result.Moved, GameMove.Result.NotInstalled -> Unit
                    else -> stopped(result)
                }
            } catch (e: CancellationException) {
                clearState(appId)
                throw e
            } catch (e: Exception) {
                events.failure(appId, "re-patch", e)
                fail(appId, InstallError.Other(e.message))
            } finally {
                directory.deleteRecursively()
            }
        }
        // A patch again works on what is already on the device and is short: quitting GamePort does not stop it.
        repatching.add(appId)
        job.invokeOnCompletion { repatching.remove(appId); keepAlive(start = false) }
        jobs[appId] = job
        job.start()
    }

    /** The work under way on [appId] is a patch of the installed game. */
    fun isRepatching(appId: Int): Boolean = appId in repatching

    fun cancel(appId: Int) {
        // In the install step a cancel gives the session up and keeps the download (see [cancelInstalling]); before it, a cancel throws the download away.
        if (operations.value[appId] is InstallState.Installing && appId !in repatching) return cancelInstalling(appId)
        jobs[appId]?.cancel()
    }

    /**
     * Opens again the confirmation window Android asked for the install under way: a window that was closed, covered or lost leaves the install waiting, and this brings it back
     * (see [PackageGateway.reopenConfirmation]). False when there is no window to open.
     */
    fun reopenInstallConfirmation(): Boolean = packages.reopenConfirmation()

    /**
     * Removes the copy of a game that a renamed install left under its old name: two of the same game would be on the device, and the old one is the one the device refuses.
     * It waits for the turn of the installs so its window is not lost behind another one. A removal nobody confirms is not forgotten: [removeLeftoverCopy] is asked again whenever
     * the game's page is opened. What the copy kept goes with it: see [LeftCopies] for when it may.
     */
    private suspend fun removeCopyNow(appId: Int, oldName: String): Boolean {
        carryExpansionFilesToCurrentCopy(appId, oldName)
        events.note(appId, "the copy installed as $oldName is removed")
        val removal = packages.uninstallInTurn(oldName)
        if (removal != PackageGateway.Outcome.Success) events.note(appId, "$oldName could not be removed ($removal), it stays on the device")
        return removal == PackageGateway.Outcome.Success
    }

    /**
     * Removes the copy under the old name before the one under the new name is installed: its big files go aside first (they come back under the new name once it is installed) and the
     * removal waits for the turn of the installs. Said in the game's events. A removal nobody confirms leaves the copy, which is then removed later as before ([removeLeftoverCopy]).
     */
    private suspend fun removeOldCopyFirst(appId: Int, oldName: String) {
        if (!packages.isInstalled(oldName)) return
        stashExpansionFiles(appId, oldName)
        events.note(appId, "the copy installed as $oldName is removed before the new one is installed")
        val removal = packages.uninstallInTurn(oldName)
        if (removal == PackageGateway.Outcome.Success) {
            events.note(appId, "$oldName removed")
        } else {
            events.note(appId, "$oldName could not be removed first ($removal): the new copy is installed beside it")
            // The files kept aside go back where they were: the old copy stays the one that holds them until it is removed later.
            restoreExpansionFiles(appId, oldName, into = oldName)
        }
    }

    /**
     * Android deletes the expansion folder of a package with the package: the copy about to be removed may hold the only copy of the game's big files (they were put back under the name the
     * game has just been installed under, or under the old one). They go to the folder of the copy that stays, and nothing is overwritten there; what cannot be moved stays where it is and
     * is said. Only when the copy that stays is known and is another package.
     */
    private suspend fun carryExpansionFilesToCurrentCopy(appId: Int, oldName: String) = withContext(Dispatchers.IO) {
        val current = installed.all()[appId]?.takeIf { it != oldName && packages.isInstalled(it) } ?: return@withContext
        // Guarded like any other stash: the look for what a patch left aside must not put it back into the folder about to be deleted.
        steppingAside += oldName
        try {
        val moved = runCatching { ObbStash.stash(obbFolder(oldName), obbStash(oldName)) }
            .onFailure { events.failure(appId, "keeping the expansion files of the copy to remove", it) }.getOrNull() ?: return@withContext
        if (moved.moved == 0 && moved.failures.isEmpty()) return@withContext
        moved.failures.forEach { events.note(appId, "expansion file of the copy to remove not kept: $it") }
        val back = runCatching { ObbStash.restore(obbStash(oldName), obbFolder(current)) }
            .onFailure { events.failure(appId, "putting the expansion files under the copy that stays", it) }.getOrNull() ?: return@withContext
        events.note(appId, "${back.moved} expansion entr${if (back.moved == 1) "y" else "ies"} of $oldName put under $current before $oldName is removed")
        back.failures.forEach { events.note(appId, "expansion file not put under $current, the copy kept aside stays: $it") }
        runCatching { alignObbVersion(current) }
        } finally {
            steppingAside -= oldName
        }
    }

    /**
     * Looks for the copy a renamed install left behind under the game's own name, and removes it. Does nothing for a game that was never renamed, or whose old copy is gone.
     * Called when the page of the game is opened: a removal that was not answered before is then tried again.
     */
    fun removeLeftoverCopy(appId: Int) = lookAtLeftCopy(appId, LeftCopies.Reason.PAGE)

    private fun lookAtLeftCopy(appId: Int, reason: LeftCopies.Reason) = withLeftCopy(appId) { leftCopies.end(appId, it, reason) }

    private fun withLeftCopy(appId: Int, act: suspend (packageName: String) -> Unit) {
        if (jobs[appId]?.isActive == true) return
        val old = adoptRenamedCopy(appId) ?: leftCopyOf(appId) ?: return
        scope.launch { act(old) }
    }

    /** The copy of the game a renamed install left on the device under its other name, or null. */
    private fun leftCopyOf(appId: Int): String? {
        val current = installedPackage(appId) ?: return null
        // A demo and its game can share a package: the copy under that name may be the other one's.
        val old = LeftCopies.leftBehind(
            appId, current, packages.originalPackageOf(current), RenamedPackages.nameFor(appId),
            keepsOwnName = gameSettings.get(appId).packageName == PackageNameMode.OFF, recorded = installed.all(),
        ) ?: return null
        // Only a copy this GamePort installed goes: the same name may be the store's own copy of the game, which is not GamePort's to remove.
        return old.takeIf { packages.isInstalled(it) && packages.ownerOf(it) == context.packageName }
    }

    /**
     * A renamed install whose record was not written (GamePort was left before it, or an earlier version wrote it after a removal that never ended) leaves the game recorded
     * under its old name while its copy under GamePort's name is on the device and is the one that starts. That copy is taken as the game, and the name
     * of the old one, to be removed, is returned; null when there is nothing to correct.
     */
    private fun adoptRenamedCopy(appId: Int): String? {
        val recorded = installed.all()[appId] ?: return null
        val renamedName = RenamedPackages.nameFor(appId)
        if (recorded == renamedName || gameSettings.get(appId).packageName == PackageNameMode.OFF) return null
        if (!packages.isInstalled(renamedName) || packages.ownerOf(renamedName) != context.packageName) return null
        if (!packages.isInstalled(recorded) || packages.ownerOf(recorded) != context.packageName) return null
        events.note(appId, "the copy installed as $renamedName is the game: the record, still on $recorded, is corrected")
        installed.put(appId, renamedName)
        return recorded
    }

    /**
     * Called when GamePort comes to the front, which is when the player is there to see Android's window: a headset closes the ones opened while nobody wears it. Every game
     * a renamed install left a copy of is looked at, one at a time through the turn of the installs.
     */
    fun removeLeftoverCopies() {
        installed.all().keys.forEach { lookAtLeftCopy(it, LeftCopies.Reason.FRONT) }
    }

    /**
     * Brings the confirmation of the install back: the window is opened again when it still exists (covered, lost behind something), and when the player closed it, which
     * ended its session, the install is asked for again so that a new one is made. [game] is the game's entry, needed to install a game that is not on the device yet.
     */
    fun askConfirmationAgain(appId: Int, game: Game?) {
        if (reopenInstallConfirmation()) return
        val patchAgain = InterruptedWork.confirmationIsOfAPatch(
            installed = installedPackage(appId) != null,
            incomplete = appId in incomplete.all(),
            hasUpdateMarker = File(downloadDirectory(appId), UPDATE_FILE).exists(),
        )
        when {
            patchAgain -> repatch(appId)
            game != null -> install(game, null)
            // Nothing can be started without the game's entry: the page goes back to what is on the device, which offers to go on.
            else -> clearState(appId)
        }
    }

    /** True while the confirmation window Android asked for can still be brought back; false once the player closed it and the install has to be asked for again. */
    fun hasInstallConfirmation(): Boolean = packages.hasConfirmationWindow()

    /**
     * Gives up an install that waits for its turn or for Android's confirmation. The session Android holds for it is given up with it. What was downloaded stays, so the game shows as
     * interrupted and goes on from the install; a game being patched again is left as it was. An install whose confirmation window was closed leaves no work behind: what the page
     * still shows of it is let go of.
     */
    fun cancelInstalling(appId: Int) {
        events.note(appId, "the install is given up from the game's page")
        if (appId in repatching) return cancel(appId)
        if (jobs[appId]?.isActive != true) return clearState(appId)
        pause(appId)
    }

    /** Stops a download but keeps the files, so it can be resumed later (it then shows as interrupted). */
    fun pause(appId: Int) {
        val job = jobs[appId]?.takeIf { it.isActive } ?: return
        paused.add(appId)
        // Remembered on disk: a download the player paused does not start again by itself when GamePort is opened.
        runCatching { File(downloadDirectory(appId), PAUSED_FILE).createNewFile() }
        job.cancel()
    }

    /**
     * GamePort is being quit: the downloads stop, keeping what they have, and go on by themselves the next time GamePort is opened (they are
     * not marked as paused by the player). Patching and installing are short and are left to finish. Returns how many were stopped.
     */
    fun stopDownloadsForExit(): Int {
        var stopped = 0
        for ((appId, job) in synchronized(jobs) { jobs.toMap() }) {
            if (!job.isActive || appId in repatching) continue
            val state = operations.value[appId]
            if (state !is InstallState.Downloading && state !is InstallState.Queued) continue
            paused.add(appId)
            job.invokeOnCompletion { paused.remove(appId) }
            job.cancel()
            events.note(appId, "GamePort was quit: the download stops here and goes on when it is opened again")
            stopped++
        }
        return stopped
    }

    /** GamePort is open again: the downloads that were left half done go on. */
    fun resumeInterruptedDownloads() {
        scope.launch { runCatching { resumeInterrupted() } }
    }

    /** Throws away an interrupted download, and removes a game that was left incomplete (the system asks to confirm its uninstall). */
    fun discard(appId: Int) {
        scope.launch {
            val leftOnDevice = incomplete.all()[appId]
            if (leftOnDevice != null && packages.isInstalled(leftOnDevice)) {
                if (packages.uninstall(leftOnDevice) != PackageGateway.Outcome.Success) return@launch
                _uninstalled.tryEmit(leftOnDevice)
                obbStash(leftOnDevice).deleteRecursively()
                installed.remove(appId)
                builds.remove(appId)
            }
            leftOnDevice?.let(handoff::clear)
            incomplete.remove(appId)
            downloadDirectory(appId).deleteRecursively()
            clearState(appId)
        }
    }

    fun uninstall(appId: Int) {
        scope.launch { uninstallNow(appId) }
    }

    /** Removes the game and what GamePort keeps for it. False when Android did not remove it (the player declined), and nothing is touched then. */
    private suspend fun uninstallNow(appId: Int): Boolean {
        val packageName = installed.all()[appId]
        if (packageName != null && packages.isInstalled(packageName)) {
            if (packages.uninstall(packageName) != PackageGateway.Outcome.Success) return false
        }
        installed.remove(appId)
        incomplete.remove(appId)
        events.forget(appId)
        packageName?.let(handoff::clear)
        packageName?.let { obbStash(it).deleteRecursively() }
        packageName?.let { _uninstalled.tryEmit(it) }
        playHistory.forget(appId)
        launchRecords.forget(appId)
        packageName?.let(runRecords::forget)
        builds.remove(appId)
        gameSettings.setDisguiseGiven(appId, false)
        reinstallNotice.forget(appId)
        leftCopies.forget(appId)
        heldMoves.remove(appId)
        downloadDirectory(appId).deleteRecursively()
        clearState(appId)
        return true
    }

    /**
     * The player said the game does not work and agreed to start again: the game is uninstalled, then installed from scratch with the same extra content as before.
     * Nothing is installed when the uninstall did not go through.
     */
    fun reinstallFromScratch(game: Game) {
        // Before anything is removed: what cannot be downloaded again must stay.
        if (isGone(game)) return
        scope.launch {
            val dlc = builds.get(game.appId)?.dlc
            val disguised = gameSettings.disguiseGiven(game.appId)
            if (uninstallNow(game.appId)) install(game, dlc, disguised)
        }
    }

    /**
     * What the installed game's request for access to shared storage comes to (see [StorageAccess]), read from the system each time: nothing is remembered, so the answer is
     * right as soon as the player comes back from the settings. Some games ask again at every resume, and on a headset that request takes the focus from the game until they
     * crash (seen with Underdogs), which is why a game that can be given the access does not start without it.
     */
    fun storageAccessOf(appId: Int): StorageAccess {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled) ?: return StorageAccess.NOT_NEEDED
        return StorageAccess.of(packages.lacksStorageAccess(packageName), packages.targetSdkOf(packageName), packages.deviceSdk, storageVisits.getInt(storageVisitsKey(appId, packageName), 0))
    }

    /** The page of the permissions of the game was opened: counted, so Play is freed if the device never gives the access (see [StorageAccess.MAX_SETTINGS_VISITS]). */
    fun markStoragePermissionSettingsOpened(appId: Int) {
        val packageName = installed.all()[appId] ?: return
        val key = storageVisitsKey(appId, packageName)
        storageVisits.edit().putInt(key, storageVisits.getInt(key, 0) + 1).apply()
    }

    /** The player chose to start the game without the access (this device does not offer it, or they do not want it): Play is never held for it again for this install. */
    fun acceptWithoutStorageAccess(appId: Int) {
        val packageName = installed.all()[appId] ?: return
        storageVisits.edit().putInt(storageVisitsKey(appId, packageName), StorageAccess.MAX_SETTINGS_VISITS).apply()
    }

    // Tied to the install the game has now: a new patch or a new version starts the count again.
    private fun storageVisitsKey(appId: Int, packageName: String) = "$appId:${packages.lastUpdateTimeOf(packageName)}"

    /** The unlocks the shim was last told about by a complete answer, per game (see [OwnedDlcList]). */
    private val dlcLists by lazy { context.getSharedPreferences("gameport_dlc_lists", Context.MODE_PRIVATE) }

    private val storageVisits by lazy { context.getSharedPreferences("gameport_storage_visits", Context.MODE_PRIVATE) }

    /** True when Play waits: the game asks for the access to files, lacks it, and the system lets it be given. */
    fun storagePermissionBlocksPlay(appId: Int): Boolean = storageAccessOf(appId) == StorageAccess.GRANTABLE

    /**
     * The system page where the game's access to files is given. Which one depends on what the game asks for: a game that asks for the special access to all files gets the page of that
     * access for this game (its switch is greyed for a game that never asked for it, as on a Quest); a game that asks for the usual storage permission gets the general page of its settings,
     * where that permission is given (a Quest sends it through its own page).
     */
    fun appSettingsIntent(appId: Int): Intent? = installed.all()[appId]?.takeIf(packages::isInstalled)?.let { packageName ->
        val uri = android.net.Uri.parse("package:$packageName")
        val filesAccess = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri)
        val intent = if (packages.requestsAllFilesAccess(packageName) && filesAccess.resolveActivity(context.packageManager) != null) filesAccess
        else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** The arguments the next start of the game gives it: the player's choice, else the developer's list, else the plain switch for VR Steam lists, on a headset. */
    fun nextLaunch(appId: Int, isVr: Boolean?): app.gameport.core.model.LaunchChoice =
        LaunchOptions.resolve(launchOptions.cached(appId), gameSettings.get(appId).launchArguments, gameDefaults.list.launchArgs[appId], isVr = isVr == true && packages.isHeadset)

    /** The intent that starts the installed game, or null when it is not installed. */
    /** [isVr] false starts a flat game as a normal window, without the immersive categories of a headset. */
    fun launchIntent(appId: Int, isVr: Boolean? = null): Intent? {
        val packageName = installed.all()[appId]?.takeIf { !belongsToOtherGamePort(it) } ?: return null
        // The player pressed Play, GamePort is in front: it is kept awake from now on (see holdForRunningGame).
        lastLaunchAt = android.os.SystemClock.elapsedRealtime()
        holdForRunningGame(true)
        alignObbVersion(packageName)
        // When the user turned it on, the apps left running in the background are asked to close, so the game starts with more memory.
        if (userSettings.freeMemoryBeforeLaunch.value) {
            val before = packages.availableMemory()
            val asked = packages.trimBackground(setOf(packageName))
            // Android closes them a moment later, and the game only starts to take memory after that: what the system has free by then tells what came back.
            scope.launch {
                kotlinx.coroutines.delay(MEMORY_SETTLE_MS)
                val freed = (packages.availableMemory() - before).coerceAtLeast(0)
                events.note(appId, "apps in the background asked to close before the start: $asked, memory back: ${freed / (1024 * 1024)} MB")
                memoryNotice.report(packageName, freed)
            }
        }
        val flat = isVr == false || !packages.isHeadset
        val arguments = nextLaunch(appId, isVr)
        // The patched game reads this mark to know GamePort started it, so it can open GamePort again when it closes.
        return packages.launchIntent(packageName, immersive = !flat)
            ?.also { intent ->
                LaunchOptions.unityExtra(listOf(arguments.args))?.let {
                    // Unity reads the first, Godot the second; for Unreal, the hook writes the first where the engine reads its command line.
                    intent.putExtra(LaunchOptions.UNITY_EXTRA, it)
                    intent.putExtra(LaunchOptions.GODOT_EXTRA, it.split(' ').filter(String::isNotEmpty).toTypedArray())
                    events.note(appId, "started with the arguments: $it (${arguments.source.wire})")
                }
                launchRecords.asked(appId, arguments)
            }
            ?.also { it.putExtra("app.gameport.launched", true); playHistory.markPlayed(appId); events.note(appId, "$LAUNCH_NOTE: ${it.component?.flattenToShortString() ?: it.`package`}") }
    }


    /** Checked before the download: see [SpaceNeeds]. Games whose size Steam does not tell are not checked. */
    private fun notEnoughSpace(appId: Int, depots: List<AndroidDepot>): InstallError? {
        val size = depots.sumOf { it.installBytes }.takeIf { it > 0 } ?: return null
        val directory = downloadDirectory(appId).apply { mkdirs() }
        // What a resumed download already holds does not need to be found again.
        val alreadyThere = directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val needed = SpaceNeeds.toInstall(size, alreadyThere)
        val free = directory.usableSpace
        if (needed <= free) return null
        return InstallError.NotEnoughSpace(neededBytes = needed, freeBytes = free)
    }

    /** What the download holds besides the APKs (names and sizes), to tell later whether a game came with expansion files. */
    private fun besidesApks(directory: File): String {
        val files = directory.walkTopDown().onEnter { it.name != PATCHED_DIR }
            .filter { it.isFile && !it.extension.equals("apk", ignoreCase = true) }
            .map { "${it.relativeTo(directory).path.replace('\\', '/')} (${it.length()} bytes)" }
            .toList()
        if (files.isEmpty()) return "nothing"
        return files.take(MAX_PLACED_LISTED).joinToString() + if (files.size > MAX_PLACED_LISTED) " and ${files.size - MAX_PLACED_LISTED} more" else ""
    }

    /** True when the download holds expansion files: a `.obb`, or an `obb/` folder the depot spells out. */
    private fun downloadHasExpansion(directory: File): Boolean = directory.walkTopDown().onEnter { it.name != PATCHED_DIR }.any { file ->
        file.isFile && (file.name.endsWith(".obb", ignoreCase = true) || file.relativeTo(directory).path.replace('\\', '/').startsWith("obb/"))
    }

    /**
     * True for an installed game that has expansion files and whose version code an earlier patch raised: the version its files are named after and the one it
     * has may then disagree (some engines write the name they ask for into their own code). A game installed from scratch keeps its version and never is.
     */
    fun reinstallMayHelp(packageName: String): Boolean {
        val original = packages.originalVersionCodeOf(packageName) ?: return false
        val installedCode = packages.versionCodeOf(packageName) ?: return false
        // Only the expansion files named after a version code can be left unfound by a raised version; the small data files some games put beside it are not.
        return original != installedCode && ObbNames.hasVersioned(File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName").list().orEmpty().toList(), packageName)
    }

    /**
     * An installed game that is still at the version code it came with was left there on purpose (a game with expansion files keeps it, since they are named after it), and GamePort
     * cannot look in Android/obb to see them again: patching it again does not raise the code, or the game and its files would disagree.
     */
    private fun atOriginalCode(packageName: String): Boolean {
        val original = packages.originalVersionCodeOf(packageName) ?: return false
        return packages.versionCodeOf(packageName) == original
    }

    /** True when the game already has files under `Android/obb`, for a game patched again. */
    private fun deviceHasExpansion(packageName: String): Boolean =
        File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName").list()?.isNotEmpty() == true

    /**
     * True when the installed build of [appId] has expansion files, from what was written down for it (its plan, or what its files weighed), not from reading the folder:
     * some devices do not let GamePort list it. The folder is read only for a game installed before either was written down.
     */
    private fun planHasExpansion(appId: Int, packageName: String): Boolean {
        val build = builds.get(appId)
        build?.expansionPlan?.let { return it.isNotEmpty() }
        build?.expansionBytes?.let { return it > 0 }
        return deviceHasExpansion(packageName)
    }

    /** The DLC of [game] the account has, or null when the library does not tell what DLC the game has. */
    /** The game is used through the family when the copy picked for it (or the only one there is) is not the signed-in account's own. */
    private fun familySharedNow(game: app.gameport.core.model.Game): Boolean {
        val used = app.gameport.core.model.FamilyChoice.resolve(game.owners, library.accountId(), gameSettings.ownerChoice(game.appId))
            ?: return game.ownership == app.gameport.core.model.Ownership.FAMILY_SHARED
        return used != library.accountId()
    }

    /** What the patch is told about the family, kept so a later change of copy is known to need a new patch. */
    private fun familySharedOf(game: app.gameport.core.model.Game): Boolean = familySharedNow(game).also { gameSettings.setFamilyPatched(game.appId, it) }

    /** The copy picked now is not the kind the installed game was patched for (the shim was told another thing about the family). */
    fun familyNeedsRepatch(game: app.gameport.core.model.Game): Boolean {
        if (installed.all()[game.appId] == null || !app.gameport.core.model.FamilyChoice.hasChoice(game.owners)) return false
        val patched = gameSettings.familyPatched(game.appId) ?: return false
        return patched != familySharedNow(game)
    }

    /**
     * The DLC the account has, as the shim is told: the ones with files for Android, and every other one the shop lists for the game that the account owns (a game that sells unlocks as DLC
     * counts them one by one, and one that is told of none offers to buy what the account already has). The shop is asked once and kept; when it cannot be reached only the first kind goes.
     * Null for a game with no Android build: the shim then keeps saying yes to every DLC.
     */
    private suspend fun ownedDlcOf(game: Game): List<Int>? {
        val withFiles = game.androidBuild?.dlc?.filter { it.owned }?.map { it.appId } ?: return null
        val account = runCatching { library.observeLibrary().first().ownedAppIds }.getOrDefault(emptySet())
        val shop = runCatching { shopDlc.of(game.appId) }.getOrNull()
        val key = "unlocks_${game.appId}"
        val last = dlcLists.getString(key, null)?.split(',')?.mapNotNull { it.toIntOrNull() }
        val result = OwnedDlcList.of(withFiles, shop, account.takeIf { it.isNotEmpty() }.orEmpty(), last)
        // Only a complete answer becomes the reference: a patch made while the shop did not answer neither shrinks the list nor replaces what a full one said.
        if (result.complete) dlcLists.edit().putString(key, (result.ids - withFiles.toSet()).joinToString(",")).apply()
        return result.ids
    }

    /**
     * The installed games that may be missing their expansion files (see [ExpansionCheck]): GamePort cannot look in Android/obb, so it compares what Steam says the game
     * weighs with its APKs and with what was written down at the install. Looked at again whenever the library or the installed games change.
     */
    val expansionMayBeMissing: Flow<Set<Int>> = combine(library.observeLibrary(), observeAll(), verdicts.all) { loaded, _, said ->
        val installedIds = installed.all()
        loaded.games.filter { it.appId in installedIds }.mapNotNull { game ->
            val packageName = installedIds[game.appId] ?: return@mapNotNull null
            if (!packages.isInstalled(packageName)) return@mapNotNull null
            // A game that said its files are all there, for this build, is no longer a doubt; one that said some are missing is told apart (see [expansionMissing]).
            val verdict = said[game.appId]?.takeIf { it.manifests == builds.get(game.appId)?.manifests }
            if (verdict != null && verdict.state != ExpansionVerdict.State.UNKNOWN) return@mapNotNull null
            val apkBytes = packages.apkFilesOf(packageName).sumOf { it.length() }
            game.appId.takeIf { ExpansionCheck.mayBeMissing(game.androidBuild?.installBytes, apkBytes, builds.get(game.appId)?.expansionBytes) }
        }.toSet()
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * Every game that is installed on the device, for the check of the expansion files: none is left out for the size it weighs, since a small game can have an expansion too.
     * What a game needs is told by the files Steam lists for its build (see [app.gameport.core.sync.ExpansionVerifier]), and only a game that has some is asked.
     */
    val installedOnDevice: Flow<Map<Int, Long?>> = observeAll().map { _ ->
        // With the time of the last update of each package, so that a game patched again is looked at again: the list of games alone does not change then.
        installed.all().filterValues { packages.isInstalled(it) }.mapValues { packages.lastUpdateTimeOf(it.value) }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** The installed games that said some of the files Steam lists for them are not there, by the number missing. Only for the build the game was asked about. */
    val expansionMissing: Flow<Map<Int, Int>> = combine(verdicts.all, observeAll()) { said, _ ->
        said.filter { (appId, verdict) -> verdict.state == ExpansionVerdict.State.MISSING && verdict.manifests == builds.get(appId)?.manifests && appId in installed.all() }
            .mapValues { it.value.missing }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * Puts the game's data right: the game is marked incomplete, which is what a game is whose files could not be placed, and installed again. The APK on the device stays;
     * only the files that go beside it are downloaded and placed again, and the page shows the progress like any install. When the download is another build than the one
     * installed (the depot moved on), the game is installed again with it, because those files do not belong to the APK on the device ([RepairBuild]).
     */
    fun repair(game: Game) {
        val packageName = installed.all()[game.appId]?.takeIf(packages::isInstalled) ?: return
        events.note(game.appId, "repair requested: the game is installed again to place its expansion files")
        incomplete.put(game.appId, packageName)
        install(game, builds.get(game.appId)?.dlc.orEmpty())
    }

    /**
     * The checks the player asks for on an installed game, one after the other: its expansion files under the names its engine asks for (put right on the spot, and said in the
     * game's events), the files it should have and does not, the patch left behind by a newer one, the access to storage that holds Play back, and the files the game itself said
     * are missing. Nothing is uninstalled or deleted: a game that needs its files again is only said to, and the page offers the repair or the reinstallation, each after a question.
     * The same renaming runs by itself whenever the installed games are looked at (see [runObbRule]), so what is found here is what it could not do.
     */
    suspend fun troubleshoot(appId: Int): Troubleshooting = withContext(Dispatchers.IO) {
        val packageName = installed.all()[appId]?.takeIf(packages::isInstalled) ?: return@withContext Troubleshooting()
        val folder = obbFolder(packageName)
        val unreal = packages.isUnreal(packageName)
        val original = originalPackageOf(packageName)
        val advice = mutableListOf<TroubleshootAdvice>()
        var fixed = emptyList<ObbTroubleshoot.Rename>()
        if (!belongsToOtherGamePort(packageName)) {
            // The shared naming rule, the same that runs by itself (see [runObbRule]): what it renames is said, what it cannot do for want of access is advised.
            val outcome = runObbRule(packageName)
            if (outcome != null) {
                fixed = outcome.done.filter { it.type == app.gameport.hook.ObbRule.OpType.RENAME }.map { ObbTroubleshoot.Rename(it.from, it.to) }
                if (outcome.decision.ops.any { it.type != app.gameport.hook.ObbRule.OpType.DELETE } && outcome.done.isEmpty() && !canWriteObbFolder(packageName)) advice += TroubleshootAdvice.EXPANSION_NOT_WRITABLE
            }
        }
        val expectsExpansion = (builds.get(appId)?.expansionBytes ?: 0L) > 0L
        val reason = ObbTroubleshoot.reinstallReason(filesOf(folder), packageName, original, unreal, expectsExpansion)
            ?: ObbTroubleshoot.ReinstallReason.REPORTED_MISSING.takeIf { appId in expansionMissing.first() }
        if (observePatchOutdated(appId).first()) advice += TroubleshootAdvice.PATCH_OUTDATED
        if (storagePermissionBlocksPlay(appId)) advice += TroubleshootAdvice.STORAGE_PERMISSION
        val result = Troubleshooting(fixed, advice, reason)
        events.note(appId, "troubleshooting: ${result.outcome}, ${fixed.size} file(s) renamed${fixed.joinToString(prefix = " (", postfix = ")") { "${it.from} to ${it.to}" }.takeIf { fixed.isNotEmpty() }.orEmpty()}, advice ${advice.joinToString()}, reinstall reason $reason")
        result
    }

    /** The files of a game's expansion folder, name to size (the ones at its top). */
    private fun filesOf(folder: File): Map<String, Long> = folder.listFiles()?.filter { it.isFile }?.associate { it.name to it.length() }.orEmpty()

    /** The DLC of [game] the library lists and the account does not have. */
    private fun missingDlcOf(game: Game): List<Int> = game.androidBuild?.dlc?.filter { !it.owned }?.map { it.appId }.orEmpty()

    /** Checked once the download is there: the patched copy of the APKs is written next to them. */
    private fun notEnoughSpaceToPatch(directory: File, apks: List<File>): InstallError? {
        val needed = SpaceNeeds.toPatch(apks.sumOf { it.length() })
        val free = directory.usableSpace
        return if (needed <= free) null else InstallError.NotEnoughSpace(neededBytes = needed, freeBytes = free)
    }

    /**
     * Continues the downloads left half done. Not the ones the player paused, nor the ones that failed for a reason of their own (a bad
     * download would otherwise be tried again at every start), and not a game that is installed (what is left there is something else).
     */
    private suspend fun resumeInterrupted() {
        // A patch started during a download that a kill of the app cut short.
        downloadsRoot().listFiles { file -> file.isDirectory && file.name.startsWith(EARLY_PREFIX) }?.forEach { left ->
            val appId = left.name.removePrefix(EARLY_PREFIX).substringBefore('-').toIntOrNull()
            if (appId == null || jobs[appId]?.isActive != true) left.deleteRecursively()
        }
        if (auth.offline.value || gate.updating.value) return
        for (appId in leftoverIds()) {
            val directory = downloadDirectory(appId)
            if (jobs[appId]?.isActive != true && discardPatchAgainLeftover(appId, directory)) continue
            val refusedName = leavesRefusedName(appId, directory)
            val action = InterruptedWork.resume(
                // A game left without its data is not installed yet, even when the list still holds the version it replaces.
                installed = installed.all()[appId]?.let(packages::isInstalled) == true && appId !in incomplete.all(),
                hasUpdateMarker = File(directory, UPDATE_FILE).exists(),
                paused = File(directory, PAUSED_FILE).exists(),
                failed = File(directory, FAILED_FILE).exists() && !refusedName,
                running = jobs[appId]?.isActive == true,
            )
            if (action == InterruptedWork.Resume.NO) continue
            val game = kotlinx.coroutines.withTimeoutOrNull(RESUME_LOOKUP_MS) { library.observeGame(appId).first() } ?: continue
            // Written before the try, so that it is made once whatever comes of it.
            if (refusedName && !runCatching { File(directory, CONFLICT_RETRIED_FILE).createNewFile() }.getOrDefault(false)) continue
            events.note(appId, if (refusedName) "install refused for a name nothing here holds: going on with it" else if (action == InterruptedWork.Resume.UPDATE) "update left half done: going on with it" else "download left half done: going on with it")
            if (action == InterruptedWork.Resume.UPDATE) update(game) else install(game, null)
        }
    }

    /** A work on the game is under way, or was stopped and is still putting its things away. */
    private fun isBusy(appId: Int): Boolean = synchronized(jobs) { jobs[appId]?.isCompleted == false }

    /** Whether a game, or a port, is being downloaded or installed now: the connection to Steam must not be changed under it. */
    fun anyWork(): Boolean = foreground.isRunning || synchronized(jobs) { jobs.values.any { !it.isCompleted } }

    /** Where a folder that is of no use any more is moved before it is deleted, on the same disk: whatever is found under this name goes at the next start. */
    private fun leftoverFolder(appId: Int): File = File(downloadsRoot().apply { mkdirs() }, "$LEFTOVER_PREFIX$appId-${System.nanoTime()}")

    /**
     * Deletes the files of a finished work that GamePort was stopped before it could delete (see [LeftoverCleanup]): the download of a game that is installed, that of an extra
     * content, the files that waited for a game to place them, and the copy kept aside while a game was installed over. Nothing of the game itself is touched, and what may be
     * the only copy of a game's data stays.
     */
    private fun removeLeftovers() {
        val root = downloadsRoot()
        root.listFiles { file -> file.isDirectory && file.name.startsWith(LEFTOVER_PREFIX) }?.forEach { it.deleteRecursively() }
        root.listFiles { file -> file.isDirectory && file.name.startsWith(EARLY_PREFIX) }?.forEach { left ->
            val appId = left.name.removePrefix(EARLY_PREFIX).substringBefore('-').toIntOrNull() ?: return@forEach
            removeLeftover(appId, "the patch of a download", { left.renameTo(it) }) { !isBusy(appId) }
        }
        File(root.parentFile ?: context.filesDir, DLC_DOWNLOADS).listFiles { file -> file.isDirectory }?.forEach { left ->
            val appId = left.name.substringBefore('-').toIntOrNull() ?: return@forEach
            removeLeftover(appId, "the download of an extra content", { left.renameTo(it) }) { !isBusy(appId) }
        }
        for ((appId, packageName) in installed.all()) {
            val directory = downloadDirectory(appId)
            if (hasLeftovers(appId)) removeLeftover(appId, "the download of the installed game", { directory.renameTo(it) }) {
                LeftoverCleanup.download(
                    installed = packages.isInstalled(packageName),
                    incomplete = appId in incomplete.all(),
                    hasUpdateMarker = File(directory, UPDATE_FILE).exists(),
                    running = isBusy(appId),
                    nothingToPlace = !handoff.hasStaged(packageName) && ExpansionFiles.bytesToPlace(directory, packageName, PATCHED_DIR, originalPackageOf(packageName)) == 0L,
                    complete = saidComplete(appId, packageName),
                )
            }
            if (handoff.hasStaged(packageName)) removeLeftover(appId, "the expansion files that waited for the game", { handoff.moveAway(packageName, it) }) {
                LeftoverCleanup.staged(appId in incomplete.all(), hasLeftovers(appId), handoff.isRequested(packageName), isBusy(appId), saidComplete(appId, packageName))
            }
        }
        // What was kept aside goes back first; only what could not is looked at.
        restoreLeftExpansionFiles()
        for ((appId, packageName) in installed.all()) {
            val stash = obbStash(packageName).takeIf { it.isDirectory } ?: continue
            removeLeftover(appId, "the expansion files kept aside", { stash.renameTo(it) }) {
                LeftoverCleanup.aside(packageName in steppingAside, isBusy(appId), saidComplete(appId, packageName), LeftoverCleanup.allPresent(stash, obbFolder(packageName)))
            }
        }
    }

    /** GamePort still has files of this installed game that a work cut short left: they go once the game says, since it was last installed, that it has everything. */
    fun holdsFilesFor(appId: Int): Boolean {
        val packageName = installed.all()[appId] ?: return false
        return !isBusy(appId) && (handoff.hasStaged(packageName) || obbStash(packageName).isDirectory || hasLeftovers(appId))
    }

    private fun saidComplete(appId: Int, packageName: String): Boolean =
        LeftoverCleanup.complete(verdicts.all.value[appId], builds.get(appId)?.manifests, packages.lastUpdateTimeOf(packageName))

    /**
     * Moves the folder away while no work can start, and only if it is [useless]; it is measured and deleted after, without holding anything back: that can take a while, and
     * the pages wait for the same lock.
     */
    private fun removeLeftover(appId: Int, what: String, moveTo: (File) -> Boolean, useless: () -> Boolean) {
        val aside = leftoverFolder(appId)
        if (!synchronized(jobs) { useless() && moveTo(aside) }) return
        val bytes = LeftoverCleanup.bytesOf(aside)
        val done = aside.deleteRecursively()
        events.note(appId, "left by a work that was cut short: $what, ${bytes / 1_000_000} MB, ${if (done) "removed" else "could not be removed whole"}")
    }

    /** The room GamePort's own work folders take, for a problem report: all near zero when nothing is being installed. */
    fun workFoldersReport(): String {
        val root = downloadsRoot()
        val parent = root.parentFile ?: context.filesDir
        return listOf("downloads" to root, DLC_DOWNLOADS to File(parent, DLC_DOWNLOADS), "obb-handoff" to File(parent, "obb-handoff"), "obb-stash" to File(parent, "obb-stash"), "expansion-repair" to expansionRepairRoot(), "workshop" to File(parent, "workshop"))
            .joinToString(" ") { (name, folder) -> "$name=${runCatching { LeftoverCleanup.bytesOf(folder) / 1_000_000 }.getOrDefault(-1)}MB" }
    }

    /** Throws away what a "patch again" cut short left in [directory] (see [InterruptedWork.patchAgainLeftover]). Only when no work on the game is running. */
    private fun discardPatchAgainLeftover(appId: Int, directory: File): Boolean {
        if (!InterruptedWork.patchAgainLeftover(directory.list()?.toList().orEmpty(), PATCHED_DIR)) return false
        directory.deleteRecursively()
        events.note(appId, "what a patch again cut short had left is removed: it is not a download")
        return true
    }

    /** What a download folder holds of the game itself: not what GamePort and the downloader keep for themselves. */
    private fun bytesOnDisk(directory: File): Long = directory.walkTopDown()
        .onEnter { it.name != PATCHED_DIR && it.name != ".DepotDownloader" }
        .filter { it.isFile && !it.name.startsWith(".") }
        .sumOf { it.length() }

    private fun hasLeftovers(appId: Int): Boolean = downloadDirectory(appId).list()?.isNotEmpty() == true

    private fun downloadsRoot(): File = context.getExternalFilesDir("downloads") ?: File(context.filesDir, "downloads")

    internal fun downloadDirectory(appId: Int): File = File(downloadsRoot(), appId.toString())

    /** What is in the game's download folder and what its APKs say about themselves, for a problem report. */
    fun downloadReport(appId: Int): String = buildString {
        val directory = downloadDirectory(appId)
        appendLine("download folder exists=${directory.exists()} freeSpace=${directory.usableSpace / (1024 * 1024)} MiB")
        directory.walkTopDown().filter { it.isFile }.take(500).forEach { appendLine("  ${it.relativeTo(directory).path}  ${it.length()} bytes") }
        appendLine("APKs found in the download:")
        (findApks(directory) + patchedApks(directory)).forEach { file ->
            val info = packages.inspect(file)
            appendLine("  ${file.relativeTo(directory).path}: package=${info?.packageName} versionCode=${info?.versionCode} versionName=${info?.versionName} watch=${info?.forWatch} headset=${info?.forHeadset}")
        }
    }

    private fun readChosenDlc(directory: File): Set<Int> =
        runCatching { File(directory, CHOICE_FILE).readText().split(',').mapNotNull { it.trim().toIntOrNull() }.toSet() }
            .getOrDefault(emptySet())

    private fun writeChosenDlc(directory: File, dlc: Set<Int>) {
        runCatching { File(directory, CHOICE_FILE).writeText(dlc.joinToString(",")) }
    }

    /**
     * The achievements of the game for its Steamworks shim, as the two JSON texts baked into the patched game (definitions, then what the
     * account already unlocked), or nothing. Reading them never fails a patch and never holds it up for long: a game patched without them
     * only has no achievements recorded.
     */
    private suspend fun shimAchievements(appId: Int): Pair<String?, String?> {
        val list = runCatching { kotlinx.coroutines.withTimeoutOrNull(20_000) { achievements.forShim(appId) } }.getOrNull() ?: return null to null
        return app.gameport.core.model.ShimAchievements.definitions(list.items) to app.gameport.core.model.ShimAchievements.earned(list.items)
    }

    private fun patchedDirectory(directory: File) = File(directory, PATCHED_DIR)

    private fun patchedApks(directory: File): List<File> =
        patchedDirectory(directory).listFiles { file -> file.extension.equals("apk", ignoreCase = true) }?.toList().orEmpty()

    /**
     * A download can hold several builds of one game (phone, headset, watch), all with the same package: Android
     * refuses to install them together. APKs of one package with different version codes are such builds; APKs
     * with the same version code are the parts of one build and go together. A watch build is never wanted. Among
     * the rest, the one made for this device wins; if that does not settle it, the player is asked.
     * Returns null when the player is asked and cancels.
     */
    private suspend fun chooseBuild(appId: Int, apks: List<File>): List<File>? {
        val infos = apks.map { file -> packages.inspect(file) ?: return apks }
        val builds = infos.filterNot { it.forWatch }.ifEmpty { infos }
            .groupBy { it.packageName }.values.flatMap { sameApp ->
                // One entry per build: the parts of a build share a version code.
                sameApp.groupBy { it.versionCode }.values
            }
        val byApp = builds.groupBy { it.first().packageName }
        val kept = byApp.values.flatMap { candidates ->
            if (candidates.size == 1) return@flatMap candidates.single()
            val suited = candidates.filter { build -> build.any { it.forHeadset } == packages.isHeadset }
            val pick = suited.singleOrNull() ?: askWhichBuild(appId, candidates) ?: return null
            pick
        }
        return kept.map { it.file }
    }

    private val choices = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.CompletableDeferred<String?>>()

    private suspend fun askWhichBuild(appId: Int, candidates: List<List<ApkInfo>>): List<ApkInfo>? {
        val deferred = kotlinx.coroutines.CompletableDeferred<String?>()
        choices[appId] = deferred
        setState(appId, InstallState.ChoosingVersion(candidates.map { build ->
            val main = build.first()
            VersionOption(main.file.name, main.versionName, main.versionCode, build.any { it.forHeadset })
        }))
        try {
            val chosen = deferred.await() ?: return null
            return candidates.firstOrNull { it.first().file.name == chosen }
        } finally {
            choices.remove(appId)
        }
    }

    private val duplicateChoices = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.CompletableDeferred<Boolean>>()

    /**
     * True when the install can go on. A copy of the game that GamePort did not install is signed with another key, so Android would refuse
     * the install: the player is asked whether to keep that copy (nothing is installed, the download is dropped) or to uninstall it first.
     * Nothing is uninstalled without that answer, and Android asks to confirm the uninstall as well.
     */
    private suspend fun settleDuplicate(appId: Int, packageName: String): Boolean {
        if (!packages.isInstalled(packageName) || installed.all()[appId] == packageName || incomplete.all()[appId] == packageName) return true
        // A copy this GamePort installed itself carries its name: its record may be behind (a name change it did not write down), but the copy is its own and signed the
        // same way, so installing over it is what the record meant to say. Nothing is asked. The record is written once the install is over, not here: the copy may be one whose
        // install was cut short, without its data.
        if (packages.ownerOf(packageName) == context.packageName) {
            events.note(appId, "$packageName is a copy this GamePort installed, its record was behind: it is installed over")
            return true
        }
        // Another GamePort on the device (the released one next to a test build) keeps its games: the player is told whose it is.
        val other = packages.ownerOf(packageName)?.takeIf { it != context.packageName }
        events.note(appId, "$packageName is already on the device and was not installed by this GamePort${other?.let { " ($it did)" }.orEmpty()}: the player is asked")
        val deferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
        duplicateChoices[appId] = deferred
        setState(appId, InstallState.ChoosingDuplicate(packageName, other))
        val replace = try {
            deferred.await()
        } finally {
            duplicateChoices.remove(appId)
        }
        if (!replace) {
            events.note(appId, "the player kept the copy that was installed")
            return false
        }
        val outcome = packages.uninstall(packageName)
        events.note(appId, "uninstall of the other copy: $outcome")
        return outcome == PackageGateway.Outcome.Success
    }

    /** The player's answer to [InstallState.ChoosingDuplicate]: true to uninstall the copy that is there and install this one, false to keep it. */
    fun chooseDuplicate(appId: Int, replace: Boolean) {
        duplicateChoices[appId]?.complete(replace)
    }

    /** The player's answer to [InstallState.ChoosingVersion]: the id of the build, or null to give up. */
    fun chooseVersion(appId: Int, optionId: String?) {
        choices[appId]?.complete(optionId)
    }

    /** APKs still to patch: the ones outside the folder that holds the patched results. */
    private fun findApks(directory: File): List<File> =
        directory.walkTopDown()
            .onEnter { it.name != PATCHED_DIR }
            .filter { it.isFile && it.extension.equals("apk", ignoreCase = true) && !DepotJunk.isJunk(it.relativeTo(directory).path) }
            .toList()

    /**
     * Places the game's expansion files. Files left by an earlier try go to the game itself (see [ExpansionHandoff]). Otherwise they are placed under Android/obb/<package>;
     * where Android does not let GamePort write that folder, whatever access it has, they are kept and the game places them in its own folder. False when they are not in place.
     */
    private suspend fun placeExpansionFiles(appId: Int, directory: File, packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (handoff.hasStaged(packageName)) {
            // Files that waited for the game, on a device where GamePort can now write its folder (Android 10 once the permission is given): GamePort places them.
            if (!SharedStorageAccess.usesPermission() || !canWriteObbFolder(packageName)) return@withContext deliverByGame(appId, packageName)
            val stagedProblems = mutableListOf<String>()
            val moved = ExpansionFiles.placeStaged(handoff.stagedNamed(packageName), obbFolder(packageName), stagedProblems)
            events.note(appId, "placed in Android/obb/$packageName what waited for the game: ${moved.size} file(s)")
            if (stagedProblems.isNotEmpty()) {
                events.note(appId, stagedProblems.take(MAX_PLACED_LISTED).joinToString("; "))
                return@withContext deliverByGame(appId, packageName)
            }
            handoff.clear(packageName)
        }
        val problems = mutableListOf<String>()
        val original = originalPackageOf(packageName)
        val placedDirectly = runCatching {
            val target = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")
            // Placed, then named by the shared rule; the files of the build this one replaces go once every new file is verified in place.
            val placement = ExpansionFiles.placeAndName(directory, target, packageName, PATCHED_DIR, placementRuleInput(packageName), problems, original = original)
            val placed = placement.placed
            placement.outcome?.let { noteObbJournal(packageName, "placement", it, target) }
            if (placed.isNotEmpty()) {
                events.note(appId, "placed in Android/obb/$packageName: ${placed.take(MAX_PLACED_LISTED).joinToString()}${if (placed.size > MAX_PLACED_LISTED) " and ${placed.size - MAX_PLACED_LISTED} more" else ""}")
            } else if (problems.isEmpty()) {
                events.note(appId, "no expansion file to place in Android/obb/$packageName")
            }
            problems.isEmpty()
        }.onFailure { events.failure(appId, "placing the expansion files", it) }.getOrDefault(false)
        if (placedDirectly) return@withContext true
        if (problems.isNotEmpty()) events.note(appId, "${problems.size} expansion file(s) could NOT be placed in Android/obb/$packageName: " + problems.take(MAX_PLACED_LISTED).joinToString("; "))
        // What is left of the download is kept for the game to place in its own folder.
        val staging = mutableListOf<String>()
        val kept = runCatching { handoff.stage(directory, packageName, PATCHED_DIR, placementRuleInput(packageName), staging, original) }.getOrDefault(emptyList())
        if (kept.isEmpty()) return@withContext false
        deliverByGame(appId, packageName)
    }

    private suspend fun deliverByGame(appId: Int, packageName: String): Boolean {
        events.note(appId, "Android does not let GamePort write the expansion files: the game places them in its own folder")
        setState(appId, InstallState.Finishing)
        val ok = handoff.deliver(packageName)
        if (ok) {
            events.note(appId, "the game placed its expansion files")
            handoff.clear(packageName)
        } else {
            events.note(appId, "the game could not place its expansion files: ${handoff.failureOf(packageName)}")
        }
        return ok
    }

    /**
     * The folder of a game's expansion files. The name each file must have there is decided by the shared rule (`app.gameport.hook.ObbRule`), from what the engine of the
     * installed APK asks for: the version code Android gives the package, a fixed number, or no number, depending on the engine and the part (see [runObbRule]).
     */
    private fun obbFolder(packageName: String) = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")

    private fun obbStash(packageName: String) = File(context.getExternalFilesDir("obb-stash") ?: File(context.filesDir, "obb-stash"), packageName)

    /** Puts the game's expansion files aside before it is installed over; the number of entries kept (zero when it has none or they cannot be moved). */
    private suspend fun stashExpansionFiles(appId: Int, packageName: String): Int = withContext(Dispatchers.IO) {
        steppingAside += packageName
        val result = runCatching { ObbStash.stash(obbFolder(packageName), obbStash(packageName)) }
            .onFailure { events.failure(appId, "keeping the expansion files aside", it) }
            .getOrNull() ?: return@withContext 0
        if (result.moved > 0) events.note(appId, "${result.moved} expansion entr${if (result.moved == 1) "y" else "ies"} kept aside while the game is installed over")
        result.failures.forEach { events.note(appId, "expansion file not kept aside: $it") }
        result.moved
    }

    /** Brings back the expansion files kept aside, and says what happened to each. The copy kept aside stays whenever something went wrong. */
    private suspend fun restoreExpansionFiles(appId: Int, packageName: String, into: String = packageName) = withContext(Dispatchers.IO) {
        try {
            val result = runCatching { ObbStash.restore(obbStash(packageName), obbFolder(into)) }
                .onFailure { events.failure(appId, "putting the expansion files back", it) }
                .getOrNull() ?: return@withContext
            if (result.moved > 0) events.note(appId, "${result.moved} expansion entr${if (result.moved == 1) "y" else "ies"} checked and put back")
            result.failures.forEach { events.note(appId, "expansion file not put back, the copy kept aside stays: $it") }
        } finally {
            steppingAside -= packageName
        }
    }

    /** What a patch stopped half way left aside is put back, for every installed game: found at the start and before a launch. */
    fun restoreLeftExpansionFiles() {
        val root = context.getExternalFilesDir("obb-stash") ?: return
        root.listFiles()?.filter { it.isDirectory && it.name !in steppingAside }?.forEach { stash ->
            runCatching { ObbStash.restore(stash, obbFolder(stash.name)) }
        }
    }

    private fun alignObbVersion(packageName: String) {
        if (belongsToOtherGamePort(packageName)) return
        runCatching { runObbRule(packageName) }
    }

    /**
     * Runs the shared naming rule (`app.gameport.hook.ObbRule`, the code the hook runs in the game too) on the game's expansion folder: the engine sheet read from the
     * installed APK, the plan of the installed build, the version codes and the names of the package. It renames only, never deletes, and does nothing on a doubt. What it
     * saw and did is kept for a problem report; the renames are also said in the game's events. Null when the game is not installed.
     */
    private fun runObbRule(packageName: String): app.gameport.hook.ObbRule.Outcome? {
        val input = obbRuleInput(packageName) ?: return null
        val folder = obbFolder(packageName)
        val check = input.plan()?.takeIf { plan -> plan.any { it.chunks.isNotEmpty() } }?.let { app.gameport.hook.ObbRule.FileContentCheck(folder) }
        val outcome = ExpansionFiles.applyRule(folder, input, check)
        noteObbJournal(packageName, "start or package change", outcome, folder)
        if (outcome.done.isNotEmpty()) appIdOf(packageName)?.let { events.note(it, "expansion files put under the names the game asks for: ${outcome.done.joinToString { "${it.from} to ${it.to}" }}") }
        return outcome
    }

    private fun appIdOf(packageName: String): Int? = installedPackages().entries.firstOrNull { it.value == packageName }?.key

    /** The plan of the installed build of [appId], or null when not known. */
    private fun storedPlanOf(appId: Int?): List<app.gameport.hook.ObbRule.PlanFile>? =
        appId?.let { builds.get(it) }?.expansionPlan?.mapNotNull(app.gameport.hook.ObbRule.PlanFile::decode)

    /**
     * Everything the rule reads about [packageName] but the folder (each side lists its own): also what GamePort hands to the hook (see [obbRuleFor]). Null when the game
     * is not installed.
     */
    private fun obbRuleInput(packageName: String): app.gameport.hook.ObbRule.Input? {
        val installedCode = packages.versionCodeOf(packageName) ?: return null
        val facts = apkFactsOf(packageName)
        val plan = storedPlanOf(appIdOf(packageName))
        return app.gameport.hook.ObbRule.Input()
            .sheet(facts.sheet)
            .plan(plan, if (plan == null) null else "installed build")
            .codes(installedCode, packages.originalVersionCodeOf(packageName) ?: -1L)
            .packages(packageName, listOfNotNull(originalPackageOf(packageName)))
            .apkSizes(facts.sizes)
            .sameBuild(sameBuildOf(packageName, facts, plan))
    }

    /** The rule right after a placement: the APK and the files come from the same download, so they are of the same build. */
    private fun placementRuleInput(packageName: String): app.gameport.hook.ObbRule.Input? =
        runCatching { obbRuleInput(packageName)?.sameBuild(true) }.getOrNull()

    /** The written form of the rule's input for the hook of [packageName] (see `ObbRule.Input.encode`), or null when GamePort does not know the game. */
    fun obbRuleFor(packageName: String): String? = runCatching {
        if (belongsToOtherGamePort(packageName) || appIdOf(packageName) == null) null else obbRuleInput(packageName)?.forHook()?.encode()
    }.getOrNull()

    /**
     * Whether the files are of the APK's build, by a sign other than the sizes: the release file of an Unreal game (see [ExpansionRelease]) and the GUID a Unity game
     * carries in its APK and its main file (see [ExpansionFiles.sameUnityBuild]). Null when nothing tells.
     */
    private fun sameBuildOf(packageName: String, facts: ApkEngine.Facts, plan: List<app.gameport.hook.ObbRule.PlanFile>?): Boolean? {
        val folder = obbFolder(packageName)
        val releaseInfo = runCatching { File(folder, "ReleaseInfo.txt").takeIf { it.isFile }?.readText() }.getOrNull()
        if (releaseInfo != null && ExpansionRelease.apkBehindFiles(packages.versionNameOf(packageName), releaseInfo)) return false
        val guid = facts.unityGuid ?: return null
        return ExpansionFiles.sameUnityBuild(folder, guid, plan)
    }

    /** The facts of the installed APK (see [ApkEngine]), read once per update of the package: reading an engine library takes a few seconds. */
    private fun apkFactsOf(packageName: String): ApkEngine.Facts {
        val time = packages.lastUpdateTimeOf(packageName)
        val cache = File(context.filesDir, "apk-engine/$packageName")
        if (time != null) {
            val text = runCatching { cache.takeIf { it.isFile }?.readText() }.getOrNull()
            if (text != null && text.substringBefore('\n') == time.toString()) ApkEngine.Facts.decode(text.substringAfter('\n'))?.let { return it }
        }
        val facts = ApkEngine.read(packages.apkFilesOf(packageName))
        if (time != null && facts.sheet.engine != "unknown") runCatching { cache.parentFile?.mkdirs(); cache.writeText("$time\n${facts.encode()}") }
        return facts
    }

    /** Keeps what the rule saw and did for [packageName], with the folder as GamePort lists it, for a problem report (see [obbJournalOf]). */
    private fun noteObbJournal(packageName: String, occasion: String, outcome: app.gameport.hook.ObbRule.Outcome, folder: File) {
        runCatching {
            // The rule's journal lists the folder as GamePort sees it (names and sizes).
            val text = buildString {
                append("occasion: ").append(occasion).append(" at ").append(System.currentTimeMillis()).append(" (").append(folder.name).append(")\n")
                append(outcome.journal)
            }
            ObbJournal.write(context, packageName, ObbJournal.APP, text)
        }
    }

    private fun appendObbJournal(packageName: String, text: String) {
        runCatching { ObbJournal.write(context, packageName, ObbJournal.APP, (ObbJournal.read(context, packageName, ObbJournal.APP) ?: "") + text) }
    }

    private fun installedPackages() = this.installed.all()

    /**
     * The package name the game's APK declares, when GamePort installs it under a name of its own ([RenamedPackages]): a depot names a game's expansion files
     * after it, and they have to be recognised under either name (see [ObbNames]). Null for a game installed under its own name.
     */
    private fun originalPackageOf(packageName: String): String? = packages.originalPackageOf(packageName)

    /** The package name of the other GamePort that patched [packageName], when it is not this one (a game belongs to one GamePort at a time). */
    fun otherGamePortOf(packageName: String): String? = packages.ownerOf(packageName)?.takeIf { it != context.packageName }

    private fun belongsToOtherGamePort(packageName: String) = otherGamePortOf(packageName) != null

    /**
     * Every installed game gets its expansion files named after the version it has now, whoever installed it and whenever. A game being worked on is left to that work: its
     * files are being placed while the record still holds the plan of the build before, and naming them from it would put the old file back over the new one.
     */
    private fun alignAllObbVersions() {
        restoreLeftExpansionFiles()
        for ((appId, packageName) in installed.all()) {
            if (!isBusy(appId) && appId !in incomplete.all() && packageName !in steppingAside) alignObbVersion(packageName)
        }
    }

    private fun setState(appId: Int, state: InstallState) = operations.update { it + (appId to state) }

    private fun clearState(appId: Int) {
        operations.update { it - appId }
        extrasPlan.update { it - appId }
    }

    private fun fail(appId: Int, error: InstallError): Unit {
        events.note(appId, "$FAILURE_NOTE$error")
        // Failures needing a report, and ones waiting for a player action, are not tried again by themselves at the next start.
        if (error.reportable || error == InstallError.ExpansionStoragePermission) {
            runCatching { downloadDirectory(appId).takeIf { it.exists() }?.let { File(it, FAILED_FILE).createNewFile() } }
        }
        setState(appId, InstallState.Failed(error, operations.value[appId]?.stage))
    }

    /**
     * True when the download holds files that go to `Android/obb/<package>`, GamePort cannot write there, and the access to all files can still be given. The test is a real write,
     * not the access alone: some devices let the folder be written without it, and some refuse it even with it (the game then places its own files, see [ExpansionHandoff]).
     */
    private fun placementBlockedByAccess(directory: File, downloaded: List<File>): Boolean {
        // Android 10 and earlier: a refusal does not stop the install, the game can still place its own files (see [placeExpansionFiles]).
        if (SharedStorageAccess.usesPermission() || hasAllFilesAccess() || !ExpansionStorageAccess.canAsk(context)) return false
        val packageName = downloaded.firstNotNullOfOrNull { packages.packageNameOf(it) } ?: return false
        if (ExpansionFiles.select(directory, packageName, PATCHED_DIR).isEmpty()) return false
        return !canWriteObbFolder(packageName)
    }

    private fun canWriteObbFolder(packageName: String): Boolean {
        val folder = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")
        if (!folder.isDirectory && !runCatching { folder.mkdirs() }.getOrDefault(false)) return false
        return runCatching {
            val probe = File(folder, ".gameport-write-test")
            probe.writeText("x")
            probe.delete()
        }.isSuccess
    }

    /** True when GamePort has the access to the shared storage a game's expansion files may need (see [SharedStorageAccess]). */
    private fun hasAllFilesAccess(): Boolean = SharedStorageAccess.granted(context)
}

private const val PATCHED_DIR = "patched"

/** What the event log says each time the game is started from GamePort: a problem report reads it back to tell whether the game answered. */
const val LAUNCH_NOTE = "launch requested from GamePort"

/** How long "patch all" waits for a confirmation of the system before it gives a game up and goes on. */
private const val RUN_CONFIRM_TIMEOUT_MS = 3 * 60_000L

/** How many of the files placed for a game its event log names. */
private const val MAX_PLACED_LISTED = 12

/** How long after the apps were asked to close the free memory is read again. */
private const val MEMORY_SETTLE_MS = 700L

/**
 * Tells the check of files already on disk (progress moves, nothing comes from the network) from a download.
 * It only switches after a few seconds without data, and back after a real flow, so the label does not flicker
 * when two chunks happen to finish without a byte in between.
 */
internal class VerifyingDetector(startVerifying: Boolean = false, private val now: () -> Long = System::currentTimeMillis) {
    private var lastReceived = 0L
    private var lastGrowth = now()
    private var fetchedSince = 0L
    private var verifying = startVerifying

    fun update(received: Long): Boolean {
        val delta = received - lastReceived
        lastReceived = received
        if (delta > 0) lastGrowth = now()
        if (!verifying) {
            if (now() - lastGrowth > IDLE_MS) {
                verifying = true
                fetchedSince = 0L
            }
        } else {
            fetchedSince += delta.coerceAtLeast(0)
            if (fetchedSince > BACK_TO_DOWNLOAD_BYTES) verifying = false
        }
        return verifying
    }

    private companion object {
        const val IDLE_MS = 4_000L
        const val BACK_TO_DOWNLOAD_BYTES = 512 * 1024L
    }
}
private const val CHOICE_FILE = ".gameport-dlc"

/** A recount smaller than this is noise, not worth a line in the log. */
private const val BACKWARDS_TOLERANCE = 0.002f

/** The figure shown while a game downloads never reaches 100 %: that is for when it is done. */
/** How the folder of a patch made during a download is named, beside the downloads and never inside one. */
private const val EARLY_PREFIX = "early-"

/** How a download that is of no use any more is named while it is being deleted. */
private const val LEFTOVER_PREFIX = "leftover-"
private const val DLC_DOWNLOADS = "dlc-downloads"

/** Below this much to download beside the APK, the download ends before a patch would: there is nothing to gain by starting early. */
private const val MIN_BYTES_BESIDE_FOR_AN_EARLY_PATCH = 200L * 1024 * 1024

private const val MAX_WHILE_DOWNLOADING = 0.99f

/** How often the space the files take on the device is looked at to hold the downloader's figure against it. */
private const val ALLOCATED_EVERY_MS = 3_000L

/** Written in a download's folder when the player pauses it, or when it failed for a reason of its own: GamePort does not resume it by itself. */
private const val PAUSED_FILE = ".gameport-paused"
private const val FAILED_FILE = ".gameport-failed"
/** Written in the folder of a download whose install was refused for its name, once it was tried again by itself (see [NameConflict]). */
private const val CONFLICT_RETRIED_FILE = ".gameport-conflict-retried"
/** How the event log says that a work on a game failed; the error follows. */
private const val FAILURE_NOTE = "failed: "
/** Kept in the download folder of an installed game while its update runs, so that an update cut short goes on by itself like any download. */
private const val UPDATE_FILE = ".gameport-update"

/** What GamePort waits after signing in before it resumes the downloads left half done, and how long it waits for a game's data. */
private const val RESUME_DELAY_MS = 5_000L
private const val RESUME_LOOKUP_MS = 10_000L

/**
 * The download speed, as the average over the last few seconds of what was really received. Samples are kept with their time, so the figure
 * follows the network whether bytes arrive in bursts or steadily, and falls to zero when nothing arrives (it does not stay at the last value).
 */
class SpeedMeter(private val now: () -> Long = System::currentTimeMillis, private val windowMs: Long = WINDOW_MS) {
    private class Sample(val time: Long, val bytes: Long)

    private val samples = ArrayDeque<Sample>()

    /** Feeds the bytes received so far; returns bytes per second over the window. Can be called as often as wanted, and with no new bytes. */
    @Synchronized
    fun update(receivedBytes: Long): Long {
        val time = now()
        // One sample per half second is enough: more would only make the queue long.
        if (samples.isEmpty() || time - samples.last().time >= SAMPLE_MS) samples.addLast(Sample(time, receivedBytes))
        while (samples.size > 1 && time - samples.first().time > windowMs) samples.removeFirst()
        val first = samples.first()
        val elapsed = time - first.time
        // Under a second of history is too little to say anything: the figure is not shown yet.
        if (elapsed < MIN_MS) return 0L
        return ((receivedBytes - first.bytes).coerceAtLeast(0) * 1000.0 / elapsed).toLong()
    }

    private companion object {
        const val WINDOW_MS = 5_000L
        const val SAMPLE_MS = 500L
        const val MIN_MS = 1_000L
    }
}
