package app.gameport.core.sync

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import app.gameport.core.install.InstalledGames
import app.gameport.core.settings.GameSettingsStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.FileNotFoundException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface CloudEntryPoint {
    fun coordinator(): CloudSyncCoordinator

    fun installedGames(): InstalledGames

    fun gameSettings(): GameSettingsStore

    fun controllerMappings(): app.gameport.core.settings.ControllerMappingStore

    fun deviceProfile(): app.gameport.core.device.DeviceProfile

    fun gameDefaults(): app.gameport.core.settings.GameDefaults

    fun playHistory(): app.gameport.core.settings.PlayHistoryStore
    fun launchRecords(): app.gameport.core.settings.LaunchRecords

    fun runNotes(): RunNotes

    fun playtime(): PlaytimeTracker

    fun userSettings(): app.gameport.core.settings.UserSettings

    fun reports(): ReportStore

    fun catchUp(): SaveCatchUp

    fun achievementNotifier(): AchievementNotifier

    fun sharpeningNotifier(): SharpeningNotifier

    fun gpuDriverAssets(): GpuDriverAssets

    fun gpuDriverNotifier(): GpuDriverNotifier

    fun memoryNotice(): app.gameport.core.install.MemoryNotice

    fun playDecisions(): PlayDecisions

    fun verdictAsker(): VerdictAsker


    fun lifeWatch(): LifeWatch

    fun steamAchievements(): SteamAchievementSync

    fun steamScores(): SteamScoreSync

    fun officialClient(): app.gameport.core.install.OfficialClientFiles

    fun officialClientRuns(): OfficialClientRuns

    fun auth(): app.gameport.core.steam.SteamAuthRepository

    fun expansionHandoff(): app.gameport.core.install.ExpansionHandoff

    fun workshop(): app.gameport.core.install.WorkshopRepository

    fun inGameDlc(): app.gameport.core.install.InGameDlc

    fun installs(): app.gameport.core.install.GameInstallRepository

    fun installedBuilds(): app.gameport.core.install.InstalledBuilds
}

/** Whether a starting game is told to use Valve's own Steam client, and the words for the report when not. */
internal class DuoState(val on: Boolean, val off: app.gameport.core.model.OfficialClientOff?, val words: String)

/** [computed]: why the game goes without the client, null when nothing says it should; null itself for a game GamePort does not know. A failure to tell means off. */
internal fun duoState(computed: Result<app.gameport.core.model.OfficialClientOff?>?): DuoState = when {
    computed == null -> DuoState(false, null, "")
    computed.isFailure -> DuoState(false, null, "whether it is allowed could not be told")
    else -> computed.getOrNull().let { DuoState(it == null, it, it?.words.orEmpty()) }
}

/** The last ends of the game's processes, as the hook read them from the system (Android 11 and later; none before). */
private fun officialClientExits(extras: Bundle): List<app.gameport.core.model.OfficialClientExit> {
    val pids = extras.getIntArray("exitPids") ?: return emptyList()
    val times = extras.getLongArray("exitTimes") ?: return emptyList()
    val crashed = extras.getBooleanArray("exitCrashed") ?: return emptyList()
    return (0 until minOf(pids.size, times.size, crashed.size)).map { app.gameport.core.model.OfficialClientExit(pids[it], times[it], crashed[it]) }
}

/**
 * The door patched games knock on. Android starts GamePort's process to answer, even when it was
 * closed or force-stopped. Every request is accepted only from the game it is about: the package
 * Android reports for the caller must be the package named in the request.
 *
 * Calls (all with the game's package name as the argument):
 * - `config` -> the player's settings for the game (seated mode, eye height)
 * - `ticket` -> a Steam session ticket for the game, made with the signed-in account
 * - `begin` -> status and the save rules to scan
 * - `plan` (local files, optional forced side) -> what to download, upload or ask the player
 * - `conflict` -> the player's answer once given
 * - `ack` (local files after a download) and `commit` (after uploading) -> finish a sync
 * - `local` (local files) -> what the saves are now, outside a sync
 * - `end` -> the game is done
 * - `resumed`, `alive`, `paused` -> the game is on screen, still there, gone: its playing time
 * - `log` (its last log lines, how its last runs ended) -> kept for a problem report
 * - `achievement` (the names) -> the game unlocked achievements: they are announced
 * - `official_client` -> the session of the account for Valve's own client inside the game, unless the player turned it off for that game; `official_client_state` -> whether it is ready for the lobbies and the network of the game
 * - `closed` -> the game's process is ending
 * - `workshop` (the ids of Workshop items the game asks for) -> the state of each, started when new (see [app.gameport.core.install.WorkshopRepository])
 * - `dlc` (the ids of extra contents the game asks to install) -> the state of each, installing the ones that are not there
 * - `workshop_files` (an item id) -> the files of that item; they are read through `openFile` (`workshop`)
 * - `obb_list` -> the expansion files that wait for the game, with their sizes; `obb_progress` (done, total) and `obb_done` (ok, reason) -> the game is placing them
 *   in its own folder, which GamePort cannot write on some devices (see [app.gameport.core.install.ExpansionHandoff]). Only while GamePort asked for it.
 *
 * Files travel through `openFile`: `fetch` reads a cloud file, `push` writes a file to upload.
 */
class CloudProvider : ContentProvider() {
    /**
     * A frame rate the runtime of this device does not accept is taken off the game (back to the game's own), and the game's page says which rates the device accepts. A Quest game that
     * does not yet say which Quests it is made for is left as it is: the Performance page offers the patch that makes the runtime accept the rate.
     */
    /** A Quest game that does not say which Quests it is made for: its runtime accepts the base frame rate only, and what it lists says nothing of the other games. */
    private fun needsSupportedDevices(appId: Int?): Boolean =
        appId != null && entryPoint.deviceProfile().vrPlatform?.id == app.gameport.core.model.vr.MetaQuestPlatform.id && !entryPoint.installs().declaresSupportedDevices(appId)

    private fun resetRefusedRate(packageName: String) {
        val outcome = entryPoint.reports().refreshOutcome(packageName) ?: return
        val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key ?: return
        val settings = entryPoint.gameSettings()
        val current = settings.get(appId)
        if (!outcome.shouldTakeOff(current.refreshRate, needsSupportedDevices(appId))) return
        // The note first: the page reads it when the choice changes.
        entryPoint.reports().noteRateReset(packageName, app.gameport.core.model.RateReset(outcome.asked, outcome.accepted))
        // The image size that was lowered to match the rate's smaller picture goes back with it: nothing now asks for it.
        val platform = app.gameport.core.model.vr.VrPlatforms.byId(entryPoint.deviceProfile().vrPlatform?.id)
        val cap = app.gameport.core.model.PerformanceTuning.capForMode(settings.displayRates().lowerResolutionAt(outcome.asked), settings.eyeSides(platform).screen)
        val resolution = if (cap != null && current.resolutionPercent == cap) app.gameport.core.model.PerformanceTuning.DEFAULT_RESOLUTION else current.resolutionPercent
        settings.set(appId, current.copy(refreshRate = 0, resolutionPercent = resolution))
    }

    private val entryPoint: CloudEntryPoint by lazy {
        EntryPointAccessors.fromApplication(context!!.applicationContext, CloudEntryPoint::class.java)
    }
    private val coordinator: CloudSyncCoordinator get() = entryPoint.coordinator()

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = try {
        answer(method, arg, extras)
    } catch (e: Throwable) {
        // The error goes back to the game and GamePort runs on: not a crash, but an action worth keeping in GamePort's own log.
        app.gameport.core.model.AppTrail.note("call $method from a game failed: ${e.javaClass.name}")
        throw e
    }

    private fun answer(method: String, arg: String?, extras: Bundle?): Bundle? {
        val packageName = arg
        if (packageName == null || callingPackage != packageName) {
            Log.w(TAG, "refused $method from $callingPackage for $packageName")
            return null
        }
        // The game is there: GamePort stays connected for it (see [ConnectionKeeper]), except when it says it is leaving.
        if (method != "closed" && method != "end" && !method.startsWith("obb_")) entryPoint.playtime().gameCalled()
        // GamePort was stopped since this look began, and knows nothing of it any more: no answer, rather than one that would pass for "nothing to do". The game looks again.
        if (method in OF_A_LOOK && !coordinator.isLooking(packageName)) {
            Log.w(TAG, "$method of $packageName: the look at Steam Cloud it belongs to was cut")
            return null
        }
        val callerPid = android.os.Binder.getCallingPid()
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val answer = try {
            handle(method, packageName, extras ?: Bundle.EMPTY)
        } catch (e: Exception) {
            Log.w(TAG, "$method failed", e)
            Bundle().apply { putString(STATUS, ERROR) }
        }
        // Asked every second by a running game: kept out of the record of calls, which it would fill in a few minutes.
        if (method != "image_filter") noteCall(packageName, method, callerPid, startedAt, answer, extras)
        return answer
    }

    /** Each call of the game is kept in a line (see [ReportStore.noteCall]): when it came, from which process, how long it took and how big it was. */
    private fun noteCall(packageName: String, method: String, callerPid: Int, startedAt: Long, answer: Bundle?, extras: Bundle?) {
        runCatching {
            val took = android.os.SystemClock.elapsedRealtime() - startedAt
            @Suppress("DEPRECATION")
            val bytes = extras?.keySet()?.sumOf { key -> (extras.get(key) as? ByteArray)?.size ?: 0 } ?: 0
            entryPoint.reports().noteCall(packageName, method, callerPid, "${answer?.getString(STATUS) ?: "none"} ${took}ms" + if (bytes > 0) " ${bytes}B" else "")
        }
    }

    private fun handle(method: String, packageName: String, extras: Bundle): Bundle = when (method) {
        // The player's settings for this game, read by the hook before the game starts.
        "config" -> {
            val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key
            val settings = appId?.let { entryPoint.gameSettings().get(it) }
            // The developer can pause the official Steam client: the list is read again aside when it is old, for a game that has it on. This start uses the last one read.
            val duo = duoState(appId?.let { runCatching { entryPoint.officialClient().offBecause(it) } })
            if (appId != null && (duo.on || duo.off == app.gameport.core.model.OfficialClientOff.PAUSED)) entryPoint.gameDefaults().start(app.gameport.core.settings.GameDefaults.FOR_A_PATCH_MS)
            Bundle().apply {
                // A name of its own: a game patched before, whose hook gave all its calls to Valve's client, reads another one and stays with GamePort's stand-in until it is patched again.
                val patched = appId != null && entryPoint.installs().runsSteamDuo(appId) == true
                putBoolean("steamDuo", duo.on && patched)
                putString("steamDuoOff", if (duo.on && !patched) "the game was patched before this version of the option" else duo.words)
                // The extra contents that are on the device now (the ones the account has and whose files are placed): the game is told only these are installed.
                putString("dlcInstalled", appId?.let { id -> runCatching { runBlocking { kotlinx.coroutines.withTimeoutOrNull(3_000) { entryPoint.installs().observeInstalledDlc(id).first().first } } }.getOrNull() }.orEmpty().sorted().joinToString(","))
                putString("ownedApps", runCatching { runBlocking { entryPoint.inGameDlc().ownedApps() } }.getOrDefault(emptySet()).sorted().joinToString(","))
                putString("dlcWithContent", runCatching { runBlocking { entryPoint.inGameDlc().withContent(packageName) } }.getOrDefault(emptySet()).sorted().joinToString(","))
                // The language the game is told: the player's choice, else the device's own (the system's, not the one chosen for GamePort).
                putString("steamLanguage", settings?.language?.ifEmpty { null } ?: android.content.res.Resources.getSystem().configuration.locales[0].let { app.gameport.core.model.SteamLanguage.of(it.language, it.country, it.script) })
                putBoolean("seated", settings?.seated == true)
                // The workarounds on for this game: what is built in, the player's choices, else what the developer's list names for this family.
                putString("xrWorkarounds", appId?.let { app.gameport.core.model.Workarounds.active(it, settings?.workarounds.orEmpty(), entryPoint.gameDefaults().list.workaroundsFor(it, entryPoint.deviceProfile().vrPlatform?.id) + entryPoint.installs().detectedWorkarounds(it, entryPoint.deviceProfile().vrPlatform?.id)).joinToString(",") }.orEmpty())
                // The player asked for the game's shader caches to be put aside: the hook does it before the engine reads them, then says so (graphics_cache_cleared).
                putBoolean("clearGraphicsCache", appId?.let { entryPoint.gameSettings().graphicsCacheClearRequested(it) } == true)
                // The player asked for the play space that the headset's recentering moves, for a game that keeps a fixed one: auto (where the headset has no play area), on or off.
                putString("xrRecenter", (settings?.recenter ?: app.gameport.core.model.RecenterMode.AUTO).name.lowercase())
                // The foveation that follows the eyes: kept where the device can do it (auto), always (on) or never (off).
                putString("xrEyeFoveation", (settings?.eyeFoveation ?: app.gameport.core.model.EyeFoveationMode.AUTO).name.lowercase())
                putInt("eyeCm", appId?.let { entryPoint.gameSettings().eyeHeightCm(it) } ?: 0)
                // How strongly the controllers vibrate in this game, as a percentage of what the game asks for (100 leaves it as it is).
                putInt("xrHaptics", settings?.hapticsPercent ?: app.gameport.core.model.HapticsStrength.NORMAL)
                // The tilt of the hands the player chose for a game that follows the palm ("pitch,yaw,roll" in degrees, "0,0,0" for none).
                putBoolean("xrNoSynthesis", settings?.noFrameGeneration == true)
                putInt("xrFoveation", settings?.foveation ?: -1)
                putString("xrHandTilt", (settings?.handTilt ?: app.gameport.core.model.HandTilt.NONE).layerText)
                // The Vulkan driver of the game (the player's choice, else Automatic), with the files the game takes from GamePort (see [GpuDriverAssets]); nothing for the device's own.
                val device = entryPoint.deviceProfile()
                val driver = if (appId == null || settings == null) null else app.gameport.core.model.GpuDrivers.resolve(
                    settings.gpuDriver, settings.gpuDriverFailed, entryPoint.gameDefaults().list.gpuDrivers[appId].orEmpty(), device.vrPlatform?.id, device.countedModel, device.product,
                )
                // What the player chose, empty for Automatic: reports tell it apart from the driver asked for.
                putString("xrGpuDriverChoice", settings?.gpuDriver.orEmpty())
                val driverFiles = driver?.let { entryPoint.gpuDriverAssets().files(it) }
                if (driver != null && driverFiles != null) {
                    putString("xrGpuDriver", driver.id)
                    val updated = runCatching { context!!.packageManager.getPackageInfo(context!!.packageName, 0).lastUpdateTime }.getOrDefault(0L)
                    // The patch of the game is part of the key: a game patched again gets a new try.
                    val patch = runCatching { context!!.packageManager.getApplicationInfo(packageName, android.content.pm.PackageManager.GET_META_DATA).metaData?.getInt("app.gameport.patch_version") }.getOrNull() ?: 0
                    putString("xrGpuDriverKey", settings?.gpuDriverKey(driver.id)?.let { "$it@$updated@$patch" }.orEmpty())
                    putStringArray("xrGpuDriverFiles", driverFiles)
                    putString("xrGpuDriverDebug", driver.debug)
                    putString("xrGpuDriverQuirks", driver.quirks)
                }
                // What the player asked of the device's graphics for this game (image size, frame rate, processor and graphics levels): what leaves them alone is 0, 0, -1, -1.
                // The size of the image to ask for, in pixels: the choice is a share of the device's screen for one eye (100 % is the screen's own), and it is the size the game draws
                // (the layer holds the game's own scale to it). 0 leaves the size to the game. An app that sets the graphics by itself takes over: nothing is asked then.
                val platform = app.gameport.core.model.vr.VrPlatforms.byId(entryPoint.deviceProfile().vrPlatform?.id)
                val optimized = entryPoint.gameSettings().optimizerState(platform, packageName) != app.gameport.core.settings.OptimizerState.NONE
                val screen = entryPoint.gameSettings().eyeSides(platform).screen
                // A size chosen with an earlier version is put right by what the game really drew then, before it is given to the game.
                var chosenPercent = settings?.resolutionPercent ?: 0
                if (appId != null && entryPoint.gameSettings().resolutionChosenBeforeFix(appId)) {
                    app.gameport.core.model.PerformanceTuning.carriedOver(chosenPercent, screen, entryPoint.reports().runs.value[packageName])?.let {
                        entryPoint.gameSettings().carryResolutionOver(appId, chosenPercent, it)
                        chosenPercent = it
                    }
                }
                val percent = if (optimized) 0 else chosenPercent
                val sizes = if (percent > 0 && screen != null) app.gameport.core.model.PerformanceTuning.scaledSizes(screen.first, screen.second, percent) else null
                putInt("xrResolution", sizes?.first ?: 0)
                putInt("xrResolutionHeight", sizes?.second ?: 0)
                putInt("xrRefreshRate", if (optimized) 0 else settings?.refreshRate ?: 0)
                putInt("xrCpuLevel", if (optimized) -1 else settings?.cpuLevel ?: -1)
                putInt("xrGpuLevel", if (optimized) -1 else settings?.gpuLevel ?: -1)
                // The player's controller mapping for the game, empty unless they customise it.
                putString("xrMap", appId?.let { entryPoint.controllerMappings().layerConfig(it) }.orEmpty())
                // Valve's Unreal plugin for the Steam Frame, for a game that carries it and is offered its extensions: off makes the layer leave the Frame's d-pad out, at once, with no new patch.
                putBoolean("xrFramePlugin", settings?.steamFramePlugin != false)
                // Which controllers the player asked the game to be given: auto (the default, and what a hook that does not know the key assumes), frame or touch.
                // The player's choice, else what the developer's list names for this game.
                val presentation = ControllerPresentation.of(appId?.let { entryPoint.controllerMappings().get(it).forLayer(entryPoint.deviceProfile().controllerFamily) })
                putString("xrPresent", presentation.present)
                // Kept for the hooks that only know this one: the Steam Frame's controls for a game that also has its own (off by default).
                putBoolean("xrPreferFrame", presentation.preferFrame)
                // The kind of headset (meta, pico, openxr), so the layer knows which controllers to translate onto.
                putString("xrFamily", entryPoint.deviceProfile().controllerFamily.orEmpty())
                // The sharpening of this game (see Sharpening.flags; 0 asks for nothing): its own choice, else the default.
                val defaults = entryPoint.gameSettings().defaults.value
                val family = entryPoint.deviceProfile().vrPlatform?.id
                putInt("xrImageFilter", settings?.sharpeningFlags(defaults, family) ?: app.gameport.core.model.Sharpening.flags(defaults.sharpening, family, area = defaults.sharpenArea))
                // The headset name the game is shown, from the controls it reads here (see HeadsetName).
                putString("xrSystemName", HeadsetName.shownTo(entryPoint.deviceProfile().vrPlatform?.id, appId?.let { entryPoint.controllerMappings().get(it).used }))
                // For which games to open GamePort again when the game closes. Hooks from before the choice only know the first answer.
                val mode = entryPoint.userSettings().returnMode.value
                putString("returnMode", mode.id)
                putBoolean("returnToGamePort", mode == app.gameport.core.model.ReturnMode.APP || mode == app.gameport.core.model.ReturnMode.ALL)
                // The game's original signing certificates, kept at install time: given back to the game so a check of the APK's fingerprint does not see the re-signed APK (see
                // PackageManagerFacade in the hook). An install made before this was written down carries no list; nothing is placed in the bundle.
                val installedBuild = appId?.let { entryPoint.installedBuilds().get(it) }
                installedBuild?.originalSigningCerts?.takeIf { it.isNotEmpty() }?.let { putStringArray(/* matches app.gameport.hook.OriginalSignature.BUNDLE_KEY */ "originalSigningCerts", it.toTypedArray()) }
                // The serialised SigningInfo (Base64 of the Parcel bytes): the hook rebuilds a SigningInfo through SigningInfo.CREATOR for the modern `signingInfo` field,
                // avoiding the hidden `mSigningDetails` field that Android 13+ blocks from non-system apps.
                installedBuild?.originalSigningInfoBytes?.let { putString(/* matches app.gameport.hook.OriginalSignature.BUNDLE_KEY_SIGNING_INFO */ "originalSigningInfoBytes", it) }
                // What was just given is kept for this run: what is said of it later comes from there.
                val pid = android.os.Binder.getCallingPid()
                if (appId != null) aside(packageName) { entryPoint.runNotes().started(appId, packageName, pid, this, if (sizes != null) percent else 0, optimized) }
            }
        }
        // The Steam Frame controls the game used the last time it ran (left by the OpenXR layer).
        "controller_profile" -> {
            val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key
            val controls = extras.getStringArray("controls").orEmpty().mapNotNull(app.gameport.core.model.ControlRef::parse)
            // The same file also says whether the layer gave the game a space that follows the recentering by itself.
            if (appId != null) entryPoint.gameSettings().setStageFallback(appId, extras.getBoolean("stageFallback"))
            // The layer says too whether the game has a palm pose action, for which a tilt of the hand can be chosen.
            if (appId != null) entryPoint.gameSettings().setPalmAction(appId, extras.getBoolean("palm"))
            if (appId != null) {
                // What a newer hook adds (the profiles the game proposed, which table was used, what became of the player's choice) is optional and read apart: a malformed extra is ignored.
                val extra = runCatching { ControllerProfileExtras.read(extras) }.getOrDefault(ControllerProfileExtras())
                entryPoint.controllerMappings().setDetected(appId, controls, extras.getString("source").orEmpty(), extras.getBoolean("both"), extras.getBoolean("silent"), extra.profiles, extra.used, extra.presented, extra.present, extra.table, extra.tableControls, extra.frameControls, extra.touchControls, extra.nativeControls, entryPoint.deviceProfile().controllerFamily)
            }
            Bundle().apply { putString(STATUS, OK) }
        }
        // The game came to the screen, is still there, or left it: the time it is on screen is counted (see PlaytimeTracker).
        "resumed" -> okAfter {
            watchLife(packageName, extras)
            noteRun(packageName)
            entryPoint.playtime().resumed(packageName, android.os.Binder.getCallingPid())
            // The game is on screen: what closing the apps in the background gave back can be announced over it.
            entryPoint.memoryNotice().gameShown(packageName)
        }
        "alive" -> okAfter { watchLife(packageName, extras); entryPoint.playtime().alive(packageName) }
        "paused" -> okAfter { watchLife(packageName, extras); entryPoint.playtime().paused(packageName) }
        // The game's process is ending (it quit by itself, or its last screen closed): how long it lasted shows a problem.
        // Saves it could not send are then sent by GamePort itself (see [SaveCatchUp]).
        "closed" -> okAfter {
            entryPoint.officialClientRuns().closed(packageName, android.os.Binder.getCallingPid())
            entryPoint.verdictAsker().gameClosed(packageName)
            entryPoint.playDecisions().clear(packageName)
            entryPoint.reports().left(packageName)
            entryPoint.catchUp().afterClose()
        }
        // What the saves are now, whatever the connection: the page of the game's saves shows it, and what is not sent is remembered.
        "local" -> okAfter { coordinator.observeLocal(packageName, parseFiles(extras)) }
        // What the game wrote to the system log lately and how it last ended, for a problem report.
        "log" -> okAfter {
            val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key
            entryPoint.reports().saveGameData(packageName, extras, trustedRates = !needsSupportedDevices(appId), pid = android.os.Binder.getCallingPid())
            // A crash inside Valve's Steam client sets it aside for this game.
            if (extras.containsKey("traceGz")) entryPoint.reports().bytes(packageName, "tombstone.pb")?.let { entryPoint.officialClientRuns().lookAtCrash(packageName, it, extras.getLong("traceTime")) }
            // What the game wrote about its expansion files (mounted, not found, downloader started): observations kept with the rule's journal.
            extras.getString("obbSignals")?.takeIf { it.isNotBlank() }?.let { app.gameport.core.install.ObbJournal.write(context!!, packageName, app.gameport.core.install.ObbJournal.SIGNALS, it) }
            resetRefusedRate(packageName)
        }
        // The game unlocked achievements, which the shim recorded: they are announced with a notification.
        // They are also added to the Steam account when the player chose so (see [SteamAchievementSync]).
        "achievement" -> {
            val names = extras.getStringArray("names").orEmpty().toList()
            // Kept before the game hears that they are: it tells them again otherwise, even after GamePort or itself was stopped.
            val kept = entryPoint.steamAchievements().unlocked(packageName, names, extras.getLong("account", 0L), leftFromEarlierRun = extras.getBoolean("left"))
            if (kept) entryPoint.achievementNotifier().unlocked(packageName, names, extras.getLongArray("times"))
            Bundle().apply { putString(STATUS, if (kept) OK else ERROR) }
        }
        // The game is starting: its record of unlocked achievements, in return with what the Steam account has added to it.
        "earned" -> {
            val merged = runBlocking { entryPoint.steamAchievements().mergedRecord(packageName, extras.getString("current").orEmpty()) }
            Bundle().apply {
                putString(STATUS, OK)
                if (merged != null) putString("merged", merged)
            }
        }
        // What the game asks about one of its leaderboards on Steam: to find it, to send a score, to read rows (see [SteamScoreSync]).
        "board" -> runBlocking { entryPoint.steamScores().answer(packageName, extras) }
        // The sharpening chosen for the game now, asked every second by the running game so that a change made in GamePort reaches it at once.
        "image_filter" -> {
            val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key
            val defaults = entryPoint.gameSettings().defaults.value
            val family = entryPoint.deviceProfile().vrPlatform?.id
            if (appId != null && extras.containsKey("sharpenStopped")) {
                val stopped = extras.getBoolean("sharpenStopped")
                if (entryPoint.gameSettings().setSharpeningStopped(appId, stopped) && stopped) entryPoint.sharpeningNotifier().stopped(appId, packageName)
            }
            if (appId != null && extras.containsKey("sharpenUnavailable")) entryPoint.gameSettings().setSharpeningUnavailable(appId, extras.getBoolean("sharpenUnavailable"))
            val flags = appId?.let { entryPoint.gameSettings().get(it).sharpeningFlags(defaults, family) } ?: app.gameport.core.model.Sharpening.flags(defaults.sharpening, family, area = defaults.sharpenArea)
            // The tilt of the hands too, read by the game at the same moment: a change made in GamePort reaches a running game.
            val tilt = appId?.let { entryPoint.gameSettings().get(it).handTilt } ?: app.gameport.core.model.HandTilt.NONE
            val pid = android.os.Binder.getCallingPid()
            val gpuSaid = extras.getString("gpuUsed").orEmpty()
            if (appId != null) aside(packageName) { entryPoint.runNotes().live(appId, packageName, pid, flags, tilt.layerText, gpuSaid) }
            Bundle().apply { putString(STATUS, OK); putInt("flags", flags); putString("handTilt", tilt.layerText) }
        }
        // The game did not start with the driver chosen for it: it now runs with the device's, the choice is taken back and the player told.
        "gpu_driver_failed" -> okAfter {
            val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key ?: return@okAfter
            val id = extras.getString("id").orEmpty()
            // A game patched earlier could fail a driver that had never drawn: the player's choice is not taken back on its word.
            if (extras.getBoolean("earlyDriver") && entryPoint.gameSettings().gpuDriverFailed(appId, extras.getString("key").orEmpty(), id)) entryPoint.gpuDriverNotifier().reverted(appId, packageName, id)
            val pid = android.os.Binder.getCallingPid()
            aside(packageName) { entryPoint.runNotes().gpuReverted(packageName, pid, id) }
        }
        // Sent regularly by the running game so GamePort stays connected to Steam (see `ticket`).
        "warm" -> {
            runBlocking { coordinator.warmUp() }
            Bundle().apply { putString(STATUS, OK) }
        }
        // A fresh Steam session ticket, for games that log in to their own online services.
        "ticket" -> if (!ticketAllowed(packageName)) {
            Bundle().apply { putString(STATUS, ERROR) }
        } else if (entryPoint.playDecisions().isSimulated(packageName) && !extras.getBoolean("takeOver", false) && !extras.getBoolean("quiet", false)) {
            // A test: the question is put as if another device played.
            entryPoint.playDecisions().ask(packageName, gameLabel(packageName))
            Bundle().apply { putString(STATUS, "BLOCKED"); putInt("otherApp", 0) }
        } else when (val outcome = runBlocking { coordinator.authTicket(packageName, extras.getBoolean("takeOver", false), extras.getString("identity")?.takeIf { it.isNotEmpty() }) }) {
            is CloudSyncCoordinator.TicketOutcome.Given -> Bundle().apply { putByteArray("ticket", outcome.ticket) }
            // Another device plays with the account: at the start of the game the question is put to the player, in front of it.
            is CloudSyncCoordinator.TicketOutcome.Blocked -> if (extras.getBoolean("quiet", false)) {
                Bundle().apply { putString(STATUS, ERROR) }
            } else {
                entryPoint.playDecisions().ask(packageName, gameLabel(packageName))
                Bundle().apply { putString(STATUS, "BLOCKED"); putInt("otherApp", outcome.otherApp) }
            }
            CloudSyncCoordinator.TicketOutcome.None -> Bundle().apply { putString(STATUS, ERROR) }
        }
        // The real encrypted app ticket, for the games whose own service verifies it (mod.io): asked by the game's stand-in with what the game wants put in it.
        "encryptedticket" -> {
            val ticket = if (!ticketAllowed(packageName)) {
                null
            } else {
                runBlocking { coordinator.encryptedTicket(packageName, extras.getByteArray("userdata")) }
            }
            if (ticket != null) Bundle().apply { putByteArray("ticket", ticket) } else Bundle().apply { putString(STATUS, ERROR) }
        }
        // The session of the account, for Valve's own client inside this game. It goes to a game this GamePort signed and prepared for that account, with the option on, in the answer only: it is
        // never written nor logged on the way.
        "official_client" -> Bundle().apply {
            val asked = android.os.SystemClock.elapsedRealtime()
            val files = entryPoint.officialClient()
            val pid = android.os.Binder.getCallingPid()
            // How the last run with the client ended is counted first: it decides whether this one is given it.
            entryPoint.officialClientRuns().previousExits(packageName, officialClientExits(extras))
            val appId = files.appIdFor(packageName)
            // Without a network there is no sign-in: said at once, so that the game does not wait for a client that cannot come.
            val online = context!!.hasNetwork()
            val session = if (appId == null || !online) null else runBlocking { kotlinx.coroutines.withTimeoutOrNull(OFFICIAL_CLIENT_WAIT_MS) { entryPoint.auth().sessionForGame(mayReconnect = !entryPoint.installs().anyWork()) } }
            // Looked at again after the wait, for the account of the session itself: the list of the developer may have been read meanwhile.
            val off = if (appId == null || session == null) null else files.offBecause(appId, session.steamId)
            if (appId == null || session == null || off != null) {
                val why = off?.words ?: if (appId == null) "the option is not on for this game" else if (!online) "no network" else "not connected to Steam, or a download is under way"
                putString(STATUS, ERROR)
                putString("why", why)
                entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key?.let { entryPoint.officialClientRuns().refused(it, why) }
            } else {
                entryPoint.officialClientRuns().started(packageName, appId, pid, extras.getBinder("life"), android.os.SystemClock.elapsedRealtime() - asked)
                putString(STATUS, OK)
                putString("token", session.token)
                putString("account", session.accountName)
                putLong("steamId", session.steamId)
                putInt("appId", appId)
            }
        }
        "official_client_state" -> okAfter {
            val on = extras.getBoolean("on")
            val pid = android.os.Binder.getCallingPid()
            // By the game's package: the option may have changed, or been set aside, since the game started.
            entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key?.let {
                val result = extras.getInt("result")
                val reason = extras.getString("reason")?.take(40)
                val said = reason?.let { why -> if (result != 0) "$why, result $result" else why }
                aside(packageName) { entryPoint.runNotes().officialClient(packageName, pid, if (on) app.gameport.core.model.RunChoices.CLIENT_READY else said ?: "no reason given") }
                entryPoint.officialClientRuns().ended(packageName, it, pid, on, reason, result)
            }
        }
        // The player's answer to that question: PENDING while it is open, then QUIT, KICK or PLAY.
        "playchoice" -> Bundle().apply { putString(CHOICE, entryPoint.playDecisions().answerFor(packageName)) }
        // The game gave up waiting for the answer.
        "playgiveup" -> okAfter { entryPoint.playDecisions().clear(packageName) }
        // Did GamePort start this game's process only to send its saves? Then it is not played: nothing else is set up (no ticket, no time counted).
        "catchup" -> Bundle().apply {
            putString(STATUS, OK)
            // GamePort started this process for something else than a play: the saves to send, or the expansion files to place.
            putBoolean("catchup", coordinator.isCatchUp(packageName) || entryPoint.expansionHandoff().isRequested(packageName))
        }
        "catchup_done" -> okAfter { coordinator.finishCatchUp(packageName) }
        "workshop" -> Bundle().apply {
            // What the game already holds whole ("id:size" for each), so that GamePort can drop its own copy of those.
            val have = extras.getStringArray("have").orEmpty().mapNotNull { line -> line.split(':').takeIf { it.size == 2 }?.let { (id, size) -> (id.toLongOrNull() ?: return@let null) to (size.toLongOrNull() ?: return@let null) } }.toMap()
            val answer = runBlocking { entryPoint.workshop().request(packageName, extras.getLongArray("ids")?.toList().orEmpty(), have) }
            val items = answer.items
            // The hook takes an item away from the game only when the subscriptions were read.
            putBoolean("known", answer.subscriptionsKnown)
            putString(STATUS, OK)
            // One line per item: id, phase, fraction, size on disk, folder, title, maker, last update, error (tab separated).
            putStringArray("items", items.map { listOf(it.id, it.phase.name, it.fraction, it.sizeOnDisk, it.folder, it.title.replace('\t', ' '), it.creator, it.updated, it.error.replace('\t', ' ').replace('\n', ' ')).joinToString("\t") }.toTypedArray())
        }
        "dlc" -> Bundle().apply {
            val lines = runBlocking { entryPoint.inGameDlc().request(packageName, extras.getLongArray("ids")?.map { it.toInt() }.orEmpty()) }
            putString(STATUS, OK)
            // One line per extra content: id, phase, fraction (tab separated), as for the Workshop.
            putStringArray("items", lines.map { listOf(it.id, it.phase, it.fraction).joinToString("\t") }.toTypedArray())
        }
        // The files of an installed Workshop item, for the game to copy into its own folder (it cannot enter the folders GamePort makes).
        "workshop_files" -> Bundle().apply {
            val files = entryPoint.workshop().filesOf(packageName, extras.getLong("id"))
            putString(STATUS, OK)
            putStringArray("names", files.map { it.first }.toTypedArray())
            putLongArray("sizes", files.map { it.second }.toLongArray())
        }
        "obb_list" -> Bundle().apply {
            val files = if (entryPoint.expansionHandoff().isRequested(packageName)) entryPoint.expansionHandoff().stagedNamed(packageName) else emptyList()
            putStringArray("names", files.map { it.first }.toTypedArray())
            putLongArray("sizes", files.map { it.second.length() }.toLongArray())
        }
        // The naming rule of the expansion files, for the hook to run in the game's own folder before the engine starts (same code as GamePort's, see app.gameport.hook.ObbRule).
        "graphics_cache_cleared" -> okAfter {
            entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key?.let { entryPoint.gameSettings().graphicsCacheCleared(it) }
        }
        "obb_rule" -> Bundle().apply {
            putString(STATUS, OK)
            entryPoint.installs().obbRuleFor(packageName)?.let { putString("rule", it) }
        }
        // What the hook's run of the rule saw and did, for a problem report.
        "obb_journal" -> okAfter { app.gameport.core.install.ObbJournal.write(context!!, packageName, app.gameport.core.install.ObbJournal.HOOK, extras.getString("journal").orEmpty()) }
        "obb_progress" -> okAfter { entryPoint.expansionHandoff().reportProgress(packageName, extras.getLong("done"), extras.getLong("total")) }
        "obb_done" -> okAfter { entryPoint.expansionHandoff().reportDone(packageName, extras.getBoolean("ok"), extras.getString("reason")) }
        // A hook that looks at more than one place of Steam Cloud (the Windows saves, then the Android ones) says which look this is; an older one does not.
        "begin" -> when (val result = runBlocking {
            val pass = extras.getInt("pass", 0)
            if (pass == 0 && !coordinator.isCatchUp(packageName)) noteLaunch(packageName)
            coordinator.begin(packageName, extras.getBoolean("launch", true), pass, knowsPasses = extras.containsKey("pass"))
        }) {
            is BeginResult.Ready -> Bundle().apply {
                putString(STATUS, READY)
                putBoolean("more", result.more)
                putStringArray(RULES, result.rules.map { listOf(it.localDir, it.pattern, if (it.recursive) "1" else "0", it.cloudPrefix).joinToString("\t") }.toTypedArray())
            }
            BeginResult.Offline -> Bundle().apply { putString(STATUS, OFFLINE) }
            BeginResult.Unsupported -> Bundle().apply { putString(STATUS, UNSUPPORTED) }
        }
        "plan" -> planBundle(coordinator.plan(packageName, parseFiles(extras), extras.getString(FORCE)?.let(::parseSide)))
        "conflict" -> Bundle().apply { putString(CHOICE, coordinator.answerFor(packageName)) }
        "ack" -> {
            coordinator.acknowledgeDownload(packageName, parseFiles(extras))
            Bundle().apply { putString(STATUS, OK) }
        }
        "commit" -> Bundle().apply { putString(STATUS, if (runBlocking { coordinator.commitUpload(packageName) }) OK else ERROR) }
        "end" -> {
            coordinator.end(packageName)
            Bundle().apply { putString(STATUS, OK) }
        }
        else -> Bundle().apply { putString(STATUS, ERROR) }
    }

    /** The game says it started: that is its launch, whether GamePort or the system's library started it. */
    /** The game gave its witness of life (a game patched before has none): GamePort will know the moment its process is gone. */
    private fun watchLife(packageName: String, extras: Bundle) {
        extras.getBinder("life")?.let { entryPoint.lifeWatch().watch(packageName, it) }
    }

    /** Whether Steam is asked for a ticket for this game: not when the player chose to play without it, it is then not asked again. */
    private fun ticketAllowed(packageName: String): Boolean = !entryPoint.playDecisions().playsWithout(packageName)

    private fun noteLaunch(packageName: String) {
        val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key ?: return
        entryPoint.playHistory().markPlayed(appId)
        entryPoint.reports().launched(packageName, android.os.Binder.getCallingPid())
        noteRun(packageName)
    }

    /** The game says it runs: what is known of the arguments of its run follows (see [app.gameport.core.model.LaunchRecord]). */
    private fun noteRun(packageName: String) {
        val appId = entryPoint.installedGames().all().entries.firstOrNull { it.value == packageName }?.key ?: return
        entryPoint.launchRecords().running(appId, android.os.Binder.getCallingPid())
    }

    private fun gameLabel(packageName: String): String = runCatching {
        val manager = context!!.packageManager
        manager.getApplicationInfo(packageName, 0).loadLabel(manager).toString()
    }.getOrDefault(packageName)

    /** What is only kept for later never costs the game its answer, whatever goes wrong, even while its keeper is being made. */
    private inline fun aside(packageName: String, note: () -> Unit) {
        runCatching(note).onFailure { Log.w(TAG, "$packageName: the run could not be noted", it) }
    }

    private inline fun okAfter(action: () -> Unit): Bundle {
        action()
        return Bundle().apply { putString(STATUS, OK) }
    }

    private fun planBundle(action: SyncAction): Bundle = Bundle().apply {
        when (action) {
            SyncAction.None -> putString(ACTION, "NONE")
            is SyncAction.Download -> {
                putString(ACTION, "DOWNLOAD")
                putStringArray(DOWNLOAD, action.files.map { listOf(it.name, it.rel, it.sha1, it.size, it.timestamp).joinToString("\t") }.toTypedArray())
                putStringArray(DELETE_LOCAL, action.deleteLocal.toTypedArray())
            }
            is SyncAction.Upload -> {
                putString(ACTION, "UPLOAD")
                putStringArray(UPLOAD, action.files.map { it.rel }.toTypedArray())
            }
            is SyncAction.Conflict -> putString(ACTION, "CONFLICT")
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val packageName = uri.getQueryParameter("pkg")
        if (packageName == null || callingPackage != packageName) throw FileNotFoundException("not allowed")
        return when (uri.lastPathSegment) {
            "fetch" -> {
                val file = runBlocking { coordinator.fetch(packageName, uri.getQueryParameter("name").orEmpty()) }
                    ?: throw FileNotFoundException("cloud file unavailable")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            "push" -> {
                val file = coordinator.pushTarget(packageName, uri.getQueryParameter("rel").orEmpty())
                    ?: throw FileNotFoundException("upload not expected")
                ParcelFileDescriptor.open(
                    file,
                    ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE,
                )
            }
            // One file of a Workshop item GamePort downloaded for this game.
            "workshop" -> {
                val file = entryPoint.workshop().fileOf(packageName, uri.getQueryParameter("id")?.toLongOrNull() ?: 0L, uri.getQueryParameter("name").orEmpty())
                    ?: throw FileNotFoundException("workshop file unavailable")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            // Valve's own Steam client, for a game that has it on.
            "steam_client" -> {
                val file = entryPoint.officialClient().forGame(packageName, uri.getQueryParameter("sha256").orEmpty()) ?: throw FileNotFoundException("the client is not there")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            // One file of the graphics driver chosen for this game.
            "gpu_driver" -> {
                val file = entryPoint.gpuDriverAssets().file(uri.getQueryParameter("id").orEmpty(), uri.getQueryParameter("name").orEmpty())
                    ?: throw FileNotFoundException("driver file unavailable")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            // The expansion files of this game, served to the game only while GamePort asked it to place them.
            "obb" -> {
                val file = entryPoint.expansionHandoff().fileForGame(packageName, uri.getQueryParameter("name").orEmpty())
                    ?: throw FileNotFoundException("expansion file unavailable")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            else -> throw FileNotFoundException("unknown path")
        }
    }

    private fun parseFiles(extras: Bundle): List<LocalFile> = extras.getStringArray(FILES).orEmpty().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size < 4) null else LocalFile(parts[0], parts[1], parts[2].toLongOrNull() ?: 0L, parts[3].toLongOrNull() ?: 0L)
    }

    private fun parseSide(name: String): Side? = Side.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    private companion object {
        const val TAG = "GPSync"
        const val STATUS = "status"
        const val ACTION = "action"

        /** The calls that go on with a look at Steam Cloud, and mean nothing without its `begin`. */
        val OF_A_LOOK = setOf("plan", "conflict", "ack", "commit")
        const val CHOICE = "choice"
        const val RULES = "rules"
        const val FILES = "files"
        const val FORCE = "force"
        const val DOWNLOAD = "download"
        const val DELETE_LOCAL = "deleteLocal"
        const val UPLOAD = "upload"
        const val READY = "READY"
        const val OFFLINE = "OFFLINE"
        const val UNSUPPORTED = "UNSUPPORTED"
        const val OK = "OK"

        // The game waits 15 s for the whole of it.
        const val OFFICIAL_CLIENT_WAIT_MS = 10_000L
        const val ERROR = "ERROR"
    }
}
