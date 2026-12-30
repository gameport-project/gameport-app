package app.gameport.core.sync

import android.content.Context
import android.os.Bundle
import android.util.Log
import app.gameport.core.device.DeviceProfile
import app.gameport.core.install.GameEngines
import app.gameport.core.install.GameInstallRepository
import app.gameport.core.install.PackageGateway
import app.gameport.core.model.GameEngine
import app.gameport.core.model.RunChoices
import app.gameport.core.model.Sharpening
import app.gameport.core.model.SteamConnection
import app.gameport.core.settings.GameSettingsStore
import app.gameport.core.settings.GameVerdicts
import app.gameport.core.settings.RunRecords
import app.gameport.core.steam.SteamAuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Writes down what a game was given when it started (see [RunChoices]), aside: the game never waits for it, and nothing that goes wrong here reaches it. What a running game is told afterwards
 * (the sharpening, the tilt of the hands) is written too, when it is not what it had.
 */
@Singleton
class RunNotes @Inject constructor(
    @ApplicationContext private val context: Context,
    private val records: RunRecords,
    private val settings: GameSettingsStore,
    private val installer: GameInstallRepository,
    private val device: DeviceProfile,
    private val auth: SteamAuthRepository,
    private val engines: GameEngines,
    private val packages: PackageGateway,
    private val verdicts: GameVerdicts,
) {
    // One at a time, so that what a running game is told never comes before its start.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** [given] is the answer the game gets; [sizePercent] the size behind its pixels, 0 when none was asked. */
    fun started(appId: Int, packageName: String, pid: Int, given: Bundle, sizePercent: Int, optimized: Boolean) {
        runCatching {
            val asked = read(given, RunChoices(appId, packageName, pid, System.currentTimeMillis(), sizePercent = sizePercent, optimized = optimized)).copy(
                sharpening = word(appId), sharpenArea = area(appId), sharpenStopped = stopped(appId), sharpenUnavailable = settings.sharpeningUnavailable(appId),
                offlineMode = auth.connection.value == SteamConnection.OFFLINE_MODE,
            ).let { if (it.officialClient && installer.runsSteamDuo(appId) == false) it.copy(officialClientOutcome = RunChoices.CLIENT_NEEDS_PATCH) else it }
            val pluginOn = settings.get(appId).steamFramePlugin
            scope.launch {
                runCatching { records.started(withVersions(asked, pluginOn)) }.onFailure { Log.w(TAG, "$packageName: its start could not be noted", it) }
                // Once the start is noted, and beside what is noted next. The game is loading: what takes a long reading waits for its end (see [over]).
                if (verdicts.share.value) aside(packageName) { noteEngine(records, packageName, pid) { engines.of(it, search = false) } }
            }
        }.onFailure { Log.w(TAG, "$packageName: its start could not be noted", it) }
    }

    /** The game was started with the device's driver in place of the chosen one, which it did not start with. */
    fun gpuReverted(packageName: String, pid: Int, asked: String) {
        scope.launch { runCatching { records.changed(packageName, pid) { it.copy(gpuAsked = asked, gpuReverted = true) } }.onFailure { Log.w(TAG, "$packageName: the driver could not be noted", it) } }
    }

    /** The game said whether Valve's Steam client is ready for it. After its start in the same queue, so that there is a run to note it on. */
    fun officialClient(packageName: String, pid: Int, outcome: String) {
        scope.launch { runCatching { records.changed(packageName, pid) { it.copy(officialClientOutcome = outcome) } }.onFailure { Log.w(TAG, "$packageName: the state of the Steam client could not be noted", it) } }
    }

    /** The run is over: the engine is noted again, this time with what takes a long reading. Only an answer that is sent needs it, and the answer never waits for it. */
    fun over(appId: Int, packageName: String) {
        if (verdicts.share.value) aside(packageName) { noteEngineAtEnd(records, appId, packageName, packages.lastUpdateTimeOf(packageName)) { engines.of(it) } }
    }

    private fun aside(packageName: String, note: () -> Unit) {
        scope.launch(Dispatchers.IO) { runCatching(note).onFailure { Log.w(TAG, "$packageName: its engine could not be noted", it) } }
    }

    /** Asked every second by the running game: nothing is written unless something changed. */
    fun live(appId: Int, packageName: String, pid: Int, flags: Int, tilt: String, gpuSaid: String = "") {
        runCatching {
            val stopped = stopped(appId)
            val unavailable = settings.sharpeningUnavailable(appId)
            records.changed(packageName, pid) { run ->
                (if (flags == run.sharpenFlags && tilt == run.handTilt) run else run.live(flags, word(appId), area(appId), tilt)).copy(sharpenStopped = stopped, sharpenUnavailable = unavailable).withGpu(gpuSaid)
            }
        }.onFailure { Log.w(TAG, "$packageName: a change could not be noted", it) }
    }

    private fun withVersions(run: RunChoices, pluginOn: Boolean): RunChoices {
        val info = runCatching { context.packageManager.getPackageInfo(run.packageName, 0) }.getOrNull()
        val patch = runCatching { installer.patchStateOf(run.appId) }.getOrNull()
        return run.copy(
            app = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty(),
            gameBuild = info?.versionName, gameCode = info?.longVersionCode ?: 0, patch = patch?.first ?: 0, patchUpToDate = patch?.second,
            framePlugin = runCatching { installer.steamFramePluginOf(run.appId).vote }.getOrNull()?.let { it && pluginOn },
            android = android.os.Build.VERSION.RELEASE.orEmpty(), sdk = android.os.Build.VERSION.SDK_INT, systemBuild = systemLabelOf(device),
            freeMb = runCatching { freeSpaceMb() }.getOrDefault(-1), ramMb = memoryMb(context),
        )
    }

    private fun level(appId: Int) = settings.get(appId).sharpening ?: settings.defaults.value.sharpening

    private fun word(appId: Int): String = Sharpening.reported(level(appId), device.vrPlatform?.id)

    private fun area(appId: Int): Int =
        if (!Sharpening.byGamePort(device.vrPlatform?.id) || word(appId) == "off") 0 else Sharpening.area(settings.get(appId).sharpenArea ?: settings.defaults.value.sharpenArea)

    private fun stopped(appId: Int): Boolean = settings.sharpeningStopped(appId) && !settings.get(appId).sharpeningForced

    private companion object {
        const val TAG = "GPRunNotes"

        /** What the answer to the game says, under the names the game reads. */
        fun read(answer: Bundle, run: RunChoices) = run.copy(
            sizeWidth = answer.getInt("xrResolution"), sizeHeight = answer.getInt("xrResolutionHeight"),
            refreshRate = answer.getInt("xrRefreshRate"), cpuLevel = answer.getInt("xrCpuLevel", -1), gpuLevel = answer.getInt("xrGpuLevel", -1),
            gpuAsked = answer.getString("xrGpuDriver").orEmpty(), gpuChoice = answer.getString("xrGpuDriverChoice").orEmpty(),
            sharpenFlags = answer.getInt("xrImageFilter"), handTilt = answer.getString("xrHandTilt").orEmpty(), workarounds = answer.getString("xrWorkarounds").orEmpty(),
            officialClient = answer.getBoolean("steamDuo"), officialClientOff = answer.getString("steamDuoOff").orEmpty(), seated = answer.getBoolean("seated"), eyeCm = answer.getInt("eyeCm"),
            recenter = answer.getString("xrRecenter").orEmpty(), eyeFoveation = answer.getString("xrEyeFoveation").orEmpty(), haptics = answer.getInt("xrHaptics", 100),
            present = answer.getString("xrPresent").orEmpty(), mapping = answer.getString("xrMap").orEmpty(),
        )
    }
}

/** Adds to the record of a run what the game is made with, when it is known. */
internal fun noteEngine(records: RunRecords, packageName: String, pid: Int, engineOf: (String) -> GameEngine?) {
    val engine = engineOf(packageName) ?: return
    records.changed(packageName, pid) { it.copy(engine = engine) }
}

/** The same for the last run of [appId], once it is over. [updated] is when the game was last installed or updated: a run older than that was made with files that are gone. */
internal fun noteEngineAtEnd(records: RunRecords, appId: Int, packageName: String, updated: Long?, engineOf: (String) -> GameEngine?) {
    val run = records.last(appId)?.takeIf { it.packageName == packageName } ?: return
    if (run.engine?.version != null || updated == null || run.at < updated) return
    noteEngine(records, packageName, run.pid, engineOf)
}
