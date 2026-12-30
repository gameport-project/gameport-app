package app.gameport.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the relay keeps as the build of a game: letters, digits, dots, dashes and underscores, 32 characters at most (its own rule, see `validate` in the relay). */
private val GAME_BUILD = Regex("[0-9A-Za-z._-]{1,32}")

/** What the relay keeps as a text of the device (the model, the codename, the product, the chip, the build of the system): 40 plain characters at most (its `deviceName`). Any other is left out. */
private val DEVICE_TEXT = Regex("[0-9A-Za-z][0-9A-Za-z ._+\\-/()]{0,39}")

private fun deviceText(text: String): String? = text.trim().takeIf { DEVICE_TEXT.matches(it) }

/** What a player says about a game once it has closed. [wire] is how the relay writes it. */
enum class Verdict(val wire: String) {
    WORKS("works"),

    /** The game works, but only without the network: its online or multiplayer part does not. */
    OFFLINE_ONLY("offline_only"),
    FAILS("fails"),
    ;

    companion object {
        fun fromWire(wire: String?): Verdict? = entries.firstOrNull { it.wire == wire }
    }
}

/** The family that decides which controller table a game is read through: a Samsung headset has Touch controls, so it is handled as a Quest. Everything else keeps its own. */
object ControllerFamily {
    fun of(platformId: String?, kind: String): String? = if (kind == "samsung") "meta" else platformId
}

/** The kind of device a vote comes from, in the few words the relay accepts: nothing finer than that is sent. */
object VoteDevice {
    fun of(platformId: String?, tablet: Boolean, manufacturer: String): String = when {
        platformId == "meta" -> "quest"
        platformId == "pico" -> "pico"
        // A Samsung headset is of the OpenXR family like any other; only its kind has its own name. A Samsung phone or tablet belongs to no family and stays one.
        platformId != null && manufacturer.equals("samsung", ignoreCase = true) -> "samsung"
        platformId != null -> "other"
        tablet -> "tablet"
        else -> "phone"
    }
}

/** The largest answer the relay takes, in bytes (its own limit, see its README): it refuses a larger one, which is then lost, so what is optional is left out before that. */
private const val LARGEST_BODY = 1536

/**
 * What the device and the game were like at the start of the run an answer is about (see [RunChoices.context]), as the relay takes it (its `cleanContext`): the version of Android and of the
 * system of the maker, the patch the game carried, the free space and the memory of the device (rounded), the settings the player changed for the game, and how long that run lasted. Only whole numbers and short plain names.
 * Nothing that tells one device from another.
 */
data class VoteContext(
    val android: String = "",
    val sdk: Int = 0,
    val systemBuild: String = "",
    /** The patch number the game carries, 0 when it carries none. */
    val patch: Int = 0,
    val patchUpToDate: Boolean? = null,
    val freeMb: Int = -1,
    val ramMb: Int = 0,
    /** The refresh rate, the CPU level and the GPU level the player chose for the game: 0, -1 and -1 for none. */
    val refreshRate: Int = 0,
    val cpuLevel: Int = -1,
    val gpuLevel: Int = -1,
    val runSeconds: Int = 0,
    /** The Vulkan driver of the run: the id of one of GamePort's ([GpuDrivers]) or "device", empty when not known; its version; the one the player chose, and whether the game was started without it. */
    val driver: String = "",
    val driverVersion: String = "",
    val driverAsked: String = "",
    val driverReverted: Boolean = false,
) {
    internal fun toJson() = buildJsonObject {
        android.trim().takeIf { Regex("[0-9][0-9.]{0,11}").matches(it) }?.let { put("os", it) }
        if (sdk > 0) put("sdk", sdk)
        systemBuild.trim().takeIf { Regex("[0-9A-Za-z][0-9A-Za-z ._+\\-/()]{0,39}").matches(it) }?.let { put("osb", it) }
        if (patch > 0) {
            put("pat", patch)
            patchUpToDate?.let { put("cur", it) }
        }
        if (freeMb >= 0) put("free", freeMb)
        if (ramMb > 0) put("ram", ramMb)
        if (refreshRate > 0) put("hz", refreshRate)
        if (cpuLevel >= 0) put("cpu", cpuLevel)
        if (gpuLevel >= 0) put("gpu", gpuLevel)
        if (runSeconds > 0) put("run", runSeconds)
        if (driver.isNotEmpty()) put("drv", driver)
        if (driverVersion.isNotEmpty()) put("drvv", driverVersion)
        if (driverAsked.isNotEmpty()) put("drvs", driverAsked)
        if (driverReverted) put("drvr", true)
    }
}

/** The message sent to the relay: only these fields, never a name, a path or a serial number. See the relay's README. */
data class VoteMessage(
    val appId: Int,
    val verdict: Verdict,
    val appVersion: String,
    val device: String,
    val voter: String,
    val gameBuild: String? = null,
    /** The game worked with GamePort's offline mode on (see [OfflineEvidence]). Only said when true. */
    val offline: Boolean = false,
    /** What the player ticked as going wrong, as the codes of [Symptom]. Only said for an answer that is not "it worked", and only when there is something. */
    val issues: List<String> = emptyList(),
    /** What the device calls itself (`Build.MODEL`, `Build.DEVICE`), so the project can name the exact device behind [device]. Left out when empty. */
    val model: String = "",
    val codename: String = "",
    /** The name of the product as the device gives it (`Build.PRODUCT`): a Pico says its commercial name there, which names a model code nobody listed yet. Left out when empty. */
    val product: String = "",
    /**
     * What became of the technical report that went just before this answer (see [ReportStates]): sent, waiting on the device, refused, or none. Only said for an answer that
     * says something went wrong, and only when it is known.
     */
    val report: String? = null,
    /**
     * The Discord name the player gave, to talk about their answers on the project's Discord (see [DiscordName]). Null says nothing about it; an empty one says the player has none
     * (or took it away), which the relay keeps as "none".
     */
    val discord: String? = null,
    /** How steadily the run went, when the player agreed to send it (see [Steadiness]). Left out when there is not enough play to say. */
    val steadiness: Steadiness? = null,
    /**
     * For a game that carries Valve's Unreal plugin for the Steam Frame (see [SteamFramePluginState]): true when GamePort offered the plugin's extensions to it (the game exposes the Frame's
     * d-pad), false when it carries the plugin and they were not offered. Null for any other game: nothing is said.
     */
    val framePlugin: Boolean? = null,
    /** Which of Steam's online functions the game was seen using in the run the answer is about (see [SteamOnline]). Empty says nothing: not seen is not a no. */
    val steamOnline: Set<String> = emptySet(),
    /** What the game is made with (see [GameEngine]). Null when it is not known: nothing is said. */
    val engine: GameEngine? = null,
    /** The arguments the game was started with when the player answered. Null when they are not known (a run GamePort did not start): nothing is said. */
    val launch: LaunchChoice? = null,
    /** What the device and the game were like at the answer (see [VoteContext]). Null says nothing. */
    val context: VoteContext? = null,
) {
    /** The answer with all it can say, then without the arguments, then without the context too: what is optional goes first, never the answer. */
    fun toJson(): String {
        val said = launch?.takeIf { it.sendable }
        val info = context?.takeIf { it.toJson().isNotEmpty() }
        for ((arguments, details) in listOf(said to info, null to info)) {
            write(arguments, details).takeIf { it.toByteArray().size <= LARGEST_BODY }?.let { return it }
        }
        return write(null, null)
    }

    private fun write(said: LaunchChoice?, details: VoteContext?): String = buildJsonObject {
        put("v", 1)
        put("appId", appId)
        put("verdict", verdict.wire)
        put("app", appVersion)
        put("device", device)
        put("voter", voter)
        // The relay refuses a build it cannot keep (and would refuse the whole answer for it): one that does not fit its shape is left out.
        gameBuild?.trim()?.takeIf { GAME_BUILD.matches(it) }?.let { put("game", JsonPrimitive(it)) }
        steadiness?.takeIf { it.usable }?.let { put("perf", buildJsonObject { put("seconds", it.seconds); put("held", it.held); put("target", it.target) }) }
        steadiness?.takeIf { it.usable }?.figures?.let { figures -> put("run", figures.toJson()) }
        if (offline) put("offline", true)
        if (issues.isNotEmpty()) put("issues", JsonArray(issues.map { JsonPrimitive(it) }))
        deviceText(model)?.let { put("model", it) }
        deviceText(codename)?.let { put("codename", it) }
        deviceText(product)?.let { put("product", it) }
        report?.takeIf { it in ReportStates.ALL }?.let { put("report", it) }
        discord?.let { put("discord", DiscordName.clean(it)) }
        framePlugin?.let { put("framePlugin", it) }
        if (steamOnline.isNotEmpty()) put("steamOnline", JsonArray(steamOnline.map { JsonPrimitive(it) }))
        engine?.toJson()?.let { put("engine", it) }
        said?.let { put("launch", buildJsonObject { put("args", it.args); put("source", it.source.wire) }) }
        details?.toJson()?.takeIf { it.isNotEmpty() }?.let { put("ctx", it) }
    }.toString()
}

/** The words that tell the relay what became of a report (see its README): the report goes first, and the answer says whether it got there. */
object ReportStates {
    const val SENT = "sent"

    /** Kept on the device: no connection, or the relay was busy. It goes at the next start of GamePort. */
    const val WAITING = "waiting"
    const val REFUSED = "refused"

    /** There is none: the game is not installed, or the report is too large. */
    const val NONE = "none"
    val ALL = setOf(SENT, WAITING, REFUSED, NONE)
}

/** What is known about one game: the last answer, the version of GamePort and the day it was last asked, and whether the answer reached the relay. */
@Serializable
data class GameVerdict(
    val verdict: String? = null,
    val askedFor: String? = null,
    val askedDay: String? = null,
    val sent: Boolean = true,
    /** The answer was "it worked", and the game had been played with the offline mode on. */
    val offline: Boolean = false,
    /** What the player ticked as going wrong with the answer, as codes of [Symptom]. */
    val issues: List<String> = emptyList(),
    /** What became of the report that went with the answer, as one of [ReportStates]; null when it is not known (or the answer is "it worked"). */
    val report: String? = null,
    /** The answer waits for its report to be sent, so as to say what became of it: it is not sent while this is true (see [VerdictBook.reportStated], [VerdictBook.releaseHolds]). */
    val holding: Boolean = false,
    /** How steadily the run went, when the player agreed to send it with the answer (see [Steadiness]). */
    val steadiness: Steadiness? = null,
    /** The arguments of the run, as they were known when the player answered (see [LaunchRecord]). */
    val launch: LaunchChoice? = null,
    /** What the run was started with (see [RunChoices]) and how long it lasted, in seconds; null and 0 when not known. */
    val run: RunChoices? = null,
    val runSeconds: Int = 0,
)

/** An answer that has not reached the relay yet. */
data class Answer(val appId: Int, val verdict: Verdict, val offline: Boolean, val issues: List<String> = emptyList(), val report: String? = null, val steadiness: Steadiness? = null, val launch: LaunchChoice? = null, val run: RunChoices? = null, val runSeconds: Int = 0)

/** The last sign of life of a game that is being played: when, and whether it was "the game left the screen". Kept on disk, so it outlives GamePort. */
@Serializable
data class OpenRun(val at: Long, val paused: Boolean = false, val since: Long = at)

/**
 * The answers a player gave, and the games that are waiting to be asked about, as plain data so the rules are tested without a device. A game is
 * asked about when it closes, but not twice for the same version of GamePort, unless the last answer was "it did not work": then once a day, so the
 * player can say when it works. [today] is a day, YYYY-MM-DD.
 */
@Serializable
data class VerdictBook(
    val games: Map<Int, GameVerdict> = emptyMap(),
    val pending: Set<Int> = emptySet(),
    /** The games whose last run was a clean test of the offline mode (see [OfflineEvidence]). */
    val offlineRuns: Set<Int> = emptySet(),
    /**
     * The games being played, with their last sign of life. A game the system kills cannot say it closed; when GamePort opens again (a minute or a
     * day later), a run whose last sign is old enough is a run that ended, and its question is asked.
     */
    val openRuns: Map<Int, OpenRun> = emptyMap(),
    /** How long the last run of each game lasted, in seconds, from its first sign of life to its last: what an answer says of the run it is about. */
    val lastRunSeconds: Map<Int, Int> = emptyMap(),
) {
    /** The game gave a sign of life at [at] ([paused]: it said it left the screen). */
    fun seen(appId: Int, at: Long, paused: Boolean = false): VerdictBook = copy(openRuns = openRuns + (appId to OpenRun(at, paused, openRuns[appId]?.since ?: at)))

    /** The run of the game is over, or is dealt with: it is no longer followed, and its length is kept for the answer. */
    fun runEnded(appId: Int): VerdictBook {
        val run = openRuns[appId] ?: return this
        val seconds = ((run.at - run.since) / 1000).coerceIn(0, 86_400).toInt()
        return copy(openRuns = openRuns - appId, lastRunSeconds = if (seconds > 0) lastRunSeconds + (appId to seconds) else lastRunSeconds - appId)
    }

    /** The games whose last sign of life is old enough, at [now], for their run to be over. */
    fun staleRuns(now: Long): List<Int> =
        openRuns.filter { (_, run) -> now - run.at > if (run.paused) PAUSED_STALE_MS else ALIVE_STALE_MS }.keys.toList()

    /**
     * [incompatible]: the game is known not to work, so the question is only whether it did anyway. It is asked once for each version of GamePort, whatever became of
     * it: closing the window, like answering, is the end of it (no daily return).
     */
    fun shouldAsk(appId: Int, appVersion: String, today: String, incompatible: Boolean = false): Boolean {
        val known = games[appId] ?: return true
        if (known.askedFor != appVersion) return true
        if (incompatible) return false
        // After "it did not work", and after "not now" (no answer yet), the question comes back once a day; after an answer that is not a failure, no more for this version.
        val unsettled = known.verdict == null || known.verdict == Verdict.FAILS.wire
        return unsettled && known.askedDay != today
    }

    /** A game closed: it waits to be asked about if the rules say so. [offlineRun] is whether this run proves the offline mode (see [OfflineEvidence]). */
    fun closed(appId: Int, appVersion: String, today: String, offlineRun: Boolean = false, always: Boolean = false, incompatible: Boolean = false): VerdictBook {
        val runs = if (offlineRun) offlineRuns + appId else offlineRuns - appId
        // [always]: a test build asks at every end of a run, whatever was answered before, so that a run can be tried again and again.
        return if (always || shouldAsk(appId, appVersion, today, incompatible)) copy(pending = pending + appId, offlineRuns = runs) else copy(offlineRuns = runs)
    }

    /** The game is back on screen: the run it was left from goes on, so the question about it no longer waits. */
    fun resumed(appId: Int): VerdictBook = if (appId in pending) copy(pending = pending - appId) else this

    /**
     * The player answered. [send] is false when they chose not to share: the answer stays on this device. [holdForReport] keeps the answer from going until the state of its report
     * is known ([reportStated]): the report is sent first, and the answer says what became of it. [steadiness] is what the player agreed to send about the run, if anything.
     * [noControls] is "the game works, but not the controls": the verdict stays "it worked" and the answer carries the one code [Symptom.NO_CONTROLS], which the relay keeps on that verdict.
     * [launch] is what is known of the arguments of the run at that moment, [run] what it was started with: both stay with the answer, whenever it goes. [runSpoke] is false for a run that ended
     * before it said it ran.
     */
    fun answered(appId: Int, verdict: Verdict, appVersion: String, today: String, send: Boolean, holdForReport: Boolean = false, steadiness: Steadiness? = null, noControls: Boolean = false, launch: LaunchChoice? = null, controls: Set<Symptom> = emptySet(), run: RunChoices? = null, runSpoke: Boolean = true): VerdictBook =
        copy(
            games = games + (appId to GameVerdict(verdict.wire, appVersion, today, sent = !send, offline = verdict == Verdict.WORKS && appId in offlineRuns, issues = if (noControls && verdict == Verdict.WORKS) controlCodes(controls) else emptyList(), holding = send && holdForReport, steadiness = steadiness?.takeIf { it.usable }, launch = launch, run = run?.forAnswer(), runSeconds = secondsOf(appId, runSpoke))),
            pending = pending - appId,
            offlineRuns = offlineRuns - appId,
        )

    /** How long the last run lasted. One that never said it ran ([spoke] false) has no length: the one kept is of a run before it. */
    private fun secondsOf(appId: Int, spoke: Boolean): Int = if (spoke) lastRunSeconds[appId] ?: 0 else 0

    /** The code of the controls, with what the player said more about them. */
    private fun controlCodes(said: Set<Symptom>): List<String> = listOf(Symptom.NO_CONTROLS.code) + said.filter { it.parent == Symptom.NO_CONTROLS }.map { it.code }

    /**
     * The question is put aside without being counted or remembered as asked: the game is to be tried again (it was patched, or GamePort was to be updated, before the answer could mean
     * anything), and the end of its next run asks as if this one had not happened.
     */
    fun setAside(appId: Int): VerdictBook = if (appId in pending) copy(pending = pending - appId) else this

    /** The player closed the question without answering: it is not asked again for this version. */
    fun dismissed(appId: Int, appVersion: String, today: String): VerdictBook =
        copy(games = games + (appId to (games[appId] ?: GameVerdict()).copy(askedFor = appVersion, askedDay = today)), pending = pending - appId)

    /**
     * What went wrong, ticked by the player after an answer that says something did: it is written with the answer, which goes again to the relay
     * (the relay keeps one answer for a player and a game, so it replaces the first). Nothing is kept for "it worked", or when nothing changed.
     */
    fun withIssues(appId: Int, symptoms: Set<Symptom>, send: Boolean): VerdictBook {
        val game = games[appId] ?: return this
        if (game.verdict != Verdict.FAILS.wire && game.verdict != Verdict.OFFLINE_ONLY.wire) return this
        val codes = Symptom.write(symptoms).split(',').filter { it.isNotEmpty() }
        return if (codes == game.issues) this else copy(games = games + (appId to game.copy(issues = codes, sent = !send)))
    }

    /**
     * The player reported a problem with the game by hand: that counts as "it did not work", unless they already said so, or said it only works without the
     * network (the report then adds to that answer, it does not replace it). The answer goes to the relay with the next ones.
     */
    fun reportedProblem(appId: Int, appVersion: String, today: String, send: Boolean, launch: LaunchChoice? = null, run: RunChoices? = null, runSpoke: Boolean = true): VerdictBook {
        val game = games[appId]
        // "Works only offline" was said of the run it was given for, which a later problem does not change.
        if (game?.verdict == Verdict.OFFLINE_ONLY.wire) return this
        if (game?.verdict == Verdict.FAILS.wire) {
            // The answer stays, but what is reported now is the last run, with this version of GamePort: if the answer goes again, it says that one.
            val same = if (run == null) game.run == null && runSpoke else game.run?.pid == run.pid && game.run.at == run.at
            return if (same) this else copy(games = games + (appId to game.copy(askedFor = appVersion, run = run?.forAnswer(), runSeconds = secondsOf(appId, runSpoke), launch = launch, steadiness = null)))
        }
        return answered(appId, Verdict.FAILS, appVersion, today, send, launch = launch, run = run, runSpoke = runSpoke)
    }

    /**
     * The player sent a report by hand and said the game works, so the report is only a help. An answer "it worked" is kept as it is (its steadiness, the version and the day it was
     * asked for, the offline mark, the state of its report): only [noControls] can be added to it, never taken away. An answer "works only offline" is kept too, not replaced by
     * "it worked". With no answer, or "it did not work", the answer becomes "it worked" (with the controls code when [noControls]).
     */
    fun reportedWorking(appId: Int, appVersion: String, today: String, send: Boolean, noControls: Boolean = false, launch: LaunchChoice? = null, controls: Set<Symptom> = emptySet(), run: RunChoices? = null, runSpoke: Boolean = true): VerdictBook {
        val game = games[appId]
        return when (game?.verdict) {
            Verdict.WORKS.wire -> {
                val added = if (noControls) controlCodes(controls) - game.issues.toSet() else emptyList()
                if (added.isEmpty()) this else copy(games = games + (appId to game.copy(issues = game.issues + added, sent = !send)))
            }
            Verdict.OFFLINE_ONLY.wire -> this
            else -> answered(appId, Verdict.WORKS, appVersion, today, send, noControls = noControls, launch = launch, controls = controls, run = run, runSpoke = runSpoke)
        }
    }

    /**
     * What became of the report that goes with the answer for [appId]: the answer is let go (when it was held) and goes again to the relay when the state changed, which replaces the
     * first one there. Nothing is kept for "it worked", or when nothing changed. [state] is one of [ReportStates], or null when it is not known.
     */
    fun reportStated(appId: Int, state: String?, send: Boolean): VerdictBook {
        val game = games[appId] ?: return this
        // A game that works but whose controls do not sends a report too, and its answer waits for it. The relay keeps no state of the report for "it worked", so the answer is only let go.
        if (game.verdict == Verdict.WORKS.wire && Symptom.NO_CONTROLS.code in game.issues) return if (game.holding) copy(games = games + (appId to game.copy(holding = false))) else this
        if (game.verdict != Verdict.FAILS.wire && game.verdict != Verdict.OFFLINE_ONLY.wire) return this
        val kept = state?.takeIf { it in ReportStates.ALL }
        if (!game.holding && game.report == kept) return this
        return copy(games = games + (appId to game.copy(report = kept, holding = false, sent = if (send) false else game.sent)))
    }

    /** Every answer that waited for its report is let go, as it was: the process that was sending the report is gone (GamePort was closed), so nothing will say more. */
    fun releaseHolds(): VerdictBook = if (games.values.none { it.holding }) this else copy(games = games.mapValues { (_, game) -> if (game.holding) game.copy(holding = false) else game })

    /** The answers the relay has not received yet, but for the ones that wait for their report. */
    fun unsent(): List<Answer> = games.mapNotNull { (appId, game) -> if (!game.sent && !game.holding) Verdict.fromWire(game.verdict)?.let { Answer(appId, it, game.offline, game.issues, game.report, game.steadiness, game.launch, game.run, game.runSeconds) } else null }

    /** The relay received this answer, unless the player changed it meanwhile. */
    fun sent(appId: Int, verdict: Verdict): VerdictBook {
        val game = games[appId] ?: return this
        return if (game.verdict == verdict.wire) copy(games = games + (appId to game.copy(sent = true))) else this
    }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        /** A game that said it was on screen speaks every 30 seconds: this long without a word, it is gone. */
        const val ALIVE_STALE_MS = 150_000L

        /** A game that said it left the screen and did not come back: it is gone. */
        const val PAUSED_STALE_MS = 8_000L

        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(text: String?): VerdictBook = runCatching { json.decodeFromString(serializer(), text.orEmpty()) }.getOrDefault(VerdictBook())
    }
}

/**
 * When a run of a game says something about the offline mode: it was chosen by the player (not a connection that failed), the device did have a
 * network (so it was a real choice), and no window about another device playing was opened during the launch (the game may have run without its
 * ticket for that reason). Only then is "it worked offline" added to a "it worked" answer, with no question asked.
 */
object OfflineEvidence {
    fun qualifies(connection: SteamConnection, networkAvailable: Boolean, otherDeviceAsked: Boolean): Boolean =
        connection == SteamConnection.OFFLINE_MODE && networkAvailable && !otherDeviceAsked
}

/**
 * Remembers what happened lately, so that the same thing told twice in a short time is dealt with once: the end of a run reaches GamePort from the
 * game (it says it closes) and from the follow-up of the time played (the game left the screen, or stopped speaking), whichever comes first.
 */
class RecentEvents(private val windowMs: Long) {
    private val seen = HashMap<String, Long>()

    /** True the first time [key] is seen, and again once [windowMs] has passed since the last time it counted. */
    @Synchronized
    fun firstWithin(key: String, now: Long): Boolean {
        val last = seen[key]
        if (last != null && now - last < windowMs) return false
        seen[key] = now
        return true
    }
}

/** The figures as the relay takes them (its `cleanRun`): only what is known, as whole numbers, the chip and the system build as short plain names. */
internal fun RunFigures.toJson() = buildJsonObject {
    fun number(key: String, value: Int, known: Boolean = value > 0) { if (known) put(key, value) }
    deviceText(soc)?.let { put("soc", it) }
    deviceText(osBuild)?.let { put("osBuild", it) }
    if (sizeMode.isNotEmpty()) put("sizeMode", sizeMode)
    if (sharpening.isNotEmpty()) put("sharpening", sharpening)
    if (driver.isNotEmpty()) put("driver", driver)
    if (driverVersion.isNotEmpty()) put("driverVersion", driverVersion)
    number("sharpenArea", sharpenArea)
    if (spaceWarp) put("spaceWarp", 1)
    number("ramMb", ramMb); number("sizePercent", sizePercent)
    number("drawnW", drawnWidth); number("drawnH", drawnHeight)
    number("givenW", givenWidth); number("givenH", givenHeight)
    number("recommendedW", recommendedWidth); number("recommendedH", recommendedHeight)
    number("fpsMedian", fpsMedian); number("fpsLow", fpsLow); number("fpsTarget", fpsTarget); number("fpsSamples", fpsSamples)
    number("slowestStretch", slowestStretch, known = fpsSamples > 0)
    number("peakMb", peakMb); number("minFreeMb", minFreeMb)
    number("startupS", startupSeconds, known = startupSeconds >= 0)
    number("runSeconds", runSeconds)
}
