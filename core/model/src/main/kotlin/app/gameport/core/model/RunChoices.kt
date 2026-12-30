package app.gameport.core.model

import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What one run of a game was started with, as GamePort gave it to the game when it asked: the choices of the player that were applied, the versions, and the state of the device. What is said of
 * a run afterwards (to the relay, in a report, on the game's page) comes from here, never from the settings of the moment, which the player or GamePort may have changed since.
 * [pid] and [packageName] tie it to its run. Nothing in it says who played.
 */
@Serializable
data class RunChoices(
    val appId: Int,
    val packageName: String,
    val pid: Int,
    /** When the run started, in milliseconds. */
    val at: Long,
    /** The size of the image, as a percentage of the screen's, and in pixels as it was given: 0 when nothing was asked. */
    val sizePercent: Int = 0,
    val sizeWidth: Int = 0,
    val sizeHeight: Int = 0,
    /** A tool of the device set the graphics: GamePort asked for nothing. */
    val optimized: Boolean = false,
    val refreshRate: Int = 0,
    val cpuLevel: Int = -1,
    val gpuLevel: Int = -1,
    /** The device refused the rate, or the game set its own: known once the run has been going. */
    val rateNotApplied: Boolean = false,
    /** The number the layer was given for the sharpening, and what it stands for ([Sharpening.reported], without its own stop). */
    val sharpenFlags: Int = 0,
    val sharpening: String = "",
    val sharpenArea: Int = 0,
    /** The layer said the sharpening stopped itself in this run, or cannot be done in this game. */
    val sharpenStopped: Boolean = false,
    val sharpenUnavailable: Boolean = false,
    val handTilt: String = "",
    /** The Vulkan driver asked for ([GpuDrivers], empty for the device's own), then what the game said it renders with: whether that is the chosen one, its name and its version. */
    val gpuAsked: String = "",
    /** What the player had chosen: empty for Automatic, "device" or a driver's id; null for a run noted by an earlier version, where the driver asked for was the choice. */
    val gpuChoice: String? = null,
    val gpuChosenUsed: Boolean? = null,
    val gpuName: String = "",
    val gpuVersion: String = "",
    /** The game did not start with the chosen driver before, and was started with the device's. */
    val gpuReverted: Boolean = false,
    val workarounds: String = "",
    /** The option of Valve's Steam client was on for this run, and what came of it: [CLIENT_READY], [CLIENT_NEEDS_PATCH], the reason the game gave, or empty as long as it said nothing. */
    val officialClient: Boolean = false,
    val officialClientOutcome: String = "",
    /** Why the option was not on for this run ([OfficialClientOff.words]), empty when it was or when it is not known. */
    val officialClientOff: String = "",
    val seated: Boolean = false,
    val eyeCm: Int = 0,
    val recenter: String = "",
    val eyeFoveation: String = "",
    val haptics: Int = HapticsStrength.NORMAL,
    /** The controllers the game was asked to be given, and the mapping as the layer reads it. */
    val present: String = "",
    val mapping: String = "",
    /** For a game that carries Valve's plugin for the Steam Frame, whether its extensions were offered (see [VoteMessage.framePlugin]). */
    val framePlugin: Boolean? = null,
    val offlineMode: Boolean = false,
    /** The version of GamePort, of the game and of its patch. */
    val app: String = "",
    val gameBuild: String? = null,
    val gameCode: Long = 0,
    val patch: Int = 0,
    val patchUpToDate: Boolean? = null,
    val android: String = "",
    val sdk: Int = 0,
    val systemBuild: String = "",
    val freeMb: Int = -1,
    val ramMb: Int = 0,
    /** What the player changed while the game was running, among what reaches a running game ([SHARPENING], [HAND_TILT]): the run had more than one value of it. */
    val changed: Set<String> = emptySet(),
    /** Which of Steam's online functions the game was seen using so far (see [SteamOnline]): known as the run goes. */
    val steamOnline: Set<String> = emptySet(),
    /** What the game is made with, null when it is not known: read aside, so it can come a moment after the start. */
    val engine: GameEngine? = null,
) {
    /** What the running game was told now. The same values as before change nothing. */
    fun live(flags: Int, word: String, area: Int, tilt: String): RunChoices {
        val sharpened = flags != sharpenFlags
        val tilted = tilt != handTilt
        if (!sharpened && !tilted) return this
        return copy(
            sharpenFlags = flags, sharpening = if (sharpened) word else sharpening, sharpenArea = if (sharpened) area else sharpenArea, handTilt = tilt,
            changed = changed + listOfNotNull(SHARPENING.takeIf { sharpened }, HAND_TILT.takeIf { tilted }),
        )
    }

    /** The driver of this run as reports say it: the id of the chosen one, "device", or empty when the game did not say. */
    val gpuInUse: String
        get() = when {
            gpuReverted || gpuChosenUsed == false -> "device"
            gpuChosenUsed == true -> gpuAsked
            else -> ""
        }

    /** What the layer wrote of the driver the game renders with ("chosen=1", "name=...", "version=..."). Text that says nothing changes nothing. */
    fun withGpu(said: String): RunChoices {
        val values = said.lines().mapNotNull { line -> line.indexOf('=').takeIf { it > 0 }?.let { line.substring(0, it) to line.substring(it + 1) } }.toMap()
        val chosen = values["chosen"] ?: return this
        return copy(gpuChosenUsed = chosen == "1", gpuName = values["name"].orEmpty().take(60), gpuVersion = values["version"].orEmpty().take(20))
    }

    /** Who had the lobbies and the network of Steam in this run, for a report. */
    val officialClientSaid: String
        get() = when {
            !officialClient -> if (officialClientOff.isEmpty()) "off" else "off ($officialClientOff)"
            officialClientOutcome == CLIENT_NEEDS_PATCH -> "off (the game was patched before the option existed)"
            officialClientOutcome == CLIENT_READY -> "on (ready)"
            officialClientOutcome.isEmpty() -> "asked for (the game did not say what came of it)"
            else -> "off (asked for, but not used: $officialClientOutcome)"
        }

    /** The sharpening of the whole run, or empty when it cannot be said in one word: changed during the run, or not possible in this game. */
    val sharpeningOfRun: String
        get() = when {
            SHARPENING in changed || sharpenUnavailable -> ""
            sharpenStopped && sharpenArea > 0 -> "stopped"
            else -> sharpening
        }

    /** The part of the view that was sharpened during the whole run, 0 where GamePort did not sharpen. */
    val sharpenAreaOfRun: Int get() = if (sharpeningOfRun.isEmpty() || sharpeningOfRun == "stopped") 0 else sharpenArea

    /** What came of the rate asked for, once the layer has said it. */
    fun withOutcome(outcome: RefreshOutcome?): RunChoices {
        if (outcome == null || refreshRate <= 0 || outcome.asked != refreshRate) return this
        val verdict = outcome.verdict
        return copy(rateNotApplied = verdict == RefreshOutcome.Verdict.REFUSED || verdict == RefreshOutcome.Verdict.GAME_OWN)
    }

    /** What the table of the game's calls to Steam shows of this run, as it was handed over. A table that says nothing of this run changes nothing. */
    fun withSteamCalls(table: String): RunChoices = SteamOnline.of(table)?.let { copy(steamOnline = it) } ?: this

    /** Whether the player had chosen something for the graphics of this run, and it was applied. */
    val hasGraphicsChoice: Boolean get() = sizePercent > 0 || refreshRate > 0 || cpuLevel >= 0 || gpuLevel >= 0

    /** The context of an answer about this run, which lasted [runSeconds]. */
    fun context(runSeconds: Int) = VoteContext(
        android = android, sdk = sdk, systemBuild = systemBuild, patch = patch, patchUpToDate = patchUpToDate, freeMb = freeMb, ramMb = ramMb,
        refreshRate = if (rateNotApplied) 0 else refreshRate, cpuLevel = cpuLevel, gpuLevel = gpuLevel, runSeconds = runSeconds,
        driver = gpuInUse, driverVersion = if (gpuInUse.isEmpty()) "" else gpuVersion, driverAsked = gpuChoice ?: gpuAsked, driverReverted = gpuReverted,
    )

    /** Kept with an answer: the mapping is long, and an answer does not say it. */
    fun forAnswer(): RunChoices = copy(mapping = "")

    /** What the size of the image was, as the relay takes it: a mode ("default", "custom", "optimizer", or empty when it is not known) and a percentage (0 when there is none to say). */
    fun size(stats: RunStats): Pair<String, Int> {
        // What the layer measured first: a size given to the game is a choice whatever GamePort asked, and its percentage is only known when it is the one asked.
        val given = stats.givenImage
        return when {
            given != null -> "custom" to if (near(given.first, sizeWidth) && near(given.second, sizeHeight)) sizePercent else 0
            sizePercent > 0 -> if (stats.givenWidth == RunStats.UNKNOWN) "custom" to sizePercent else "" to 0
            optimized -> "optimizer" to 0
            else -> "default" to 0
        }
    }

    private fun near(measured: Int, asked: Int): Boolean = asked > 0 && abs(measured - asked) <= asked * RunRules.DRAWN_TOLERANCE

    companion object {
        const val SHARPENING = "sharpening"
        const val HAND_TILT = "handTilt"
        const val CLIENT_READY = "ready"
        const val CLIENT_NEEDS_PATCH = "needs_patch"
    }
}

/**
 * The last runs of one game, newest first. A few are kept: GamePort can start the game's process again to send its saves between the end of a run and the answer about it.
 */
@Serializable
data class RunChoicesBook(val runs: List<RunChoices> = emptyList()) {
    /** A run starts. The system gives the number of a process again one day: the newest run with it is the one it stands for. */
    fun started(run: RunChoices): RunChoicesBook = if (run.pid <= 0) this else RunChoicesBook((listOf(run) + runs.filter { it.pid != run.pid }).take(KEPT))

    /** The run of the process [pid], or null when nothing is known of it. */
    fun of(pid: Int): RunChoices? = if (pid <= 0) null else runs.firstOrNull { it.pid == pid }

    /**
     * The last run of the game, or null when it is not known. A run is recorded when the game asks for its settings, before it says it is on screen: one that crashes at its start never says so,
     * and is still the last run. A start made only to send the saves asks for no settings, so it is never here. [launch] tells of the starts the book knows nothing of, for which nothing older stands:
     * - GamePort asked for a start after the newest run recorded: the game died before it could ask for its settings, or has not asked yet;
     * - a process that is not in the book said it ran after the newest run recorded: that run could not be recorded.
     */
    fun last(launch: LaunchRecord): RunChoices? = runs.firstOrNull()?.takeIf { newest ->
        (launch.requested == null || newest.at >= launch.requestedAt) && (of(launch.pid) != null || newest.at >= launch.spokeAt)
    }

    /** Whether the last start of the game said it ran: what a run measured and how long it lasted are known only then, else they are of a run before it. True when nothing says otherwise. */
    fun lastSpoke(launch: LaunchRecord): Boolean = launch.requested == null && last(launch).let { it == null || it.pid == launch.pid }

    fun changed(pid: Int, change: (RunChoices) -> RunChoices): RunChoicesBook {
        val run = of(pid) ?: return this
        val after = change(run)
        return if (after == run) this else RunChoicesBook(runs.map { if (it.pid == pid) after else it })
    }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val KEPT = 4
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(text: String?): RunChoicesBook = runCatching { json.decodeFromString(serializer(), text.orEmpty()) }.getOrDefault(RunChoicesBook())
    }
}
