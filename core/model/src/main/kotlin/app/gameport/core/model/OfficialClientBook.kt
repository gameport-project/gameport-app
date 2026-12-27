package app.gameport.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Why Valve's own Steam client was not used by a game, in the words the relay knows. [local]: it says nothing of the client itself, so the player is told and the relay is not. */
enum class OfficialClientProblem(val code: String, val local: Boolean = false) {
    /** Valve's file could not be downloaded, or is no longer the one GamePort knows. */
    DOWNLOAD_FAILED("download_failed"),

    /** Steam refused the session, with a result of its own. */
    REFUSED("refused"),

    /** Steam did not answer in time. */
    NO_ANSWER("no_answer"),

    /** The client could not be started in the game. */
    NOT_STARTED("not_started"),

    /** The game's process ended right after the client was started: it may be the client, the game, or the player who closed it. Kept apart, never a refusal. */
    ENDED_EARLY("ended_early"),

    /** The game asked for a lobby or for the network before the client was ready. */
    LATE("late", local = true),

    /** Steam does not list the game among those of the account. */
    NOT_LISTED("not_listed", local = true),

    /** The game was prepared for another account. */
    OTHER_ACCOUNT("other_account", local = true),

    /** The client could not be written in the game's folder. */
    STORAGE("storage", local = true),

    /** GamePort had no session to give: not connected to Steam, or a download under way. */
    NO_SESSION("no_session", local = true),

    /** The client is still being downloaded. */
    NO_FILE("no_file", local = true),
    ;

    val uncertain: Boolean get() = this == ENDED_EARLY
}

/** What was true around GamePort when a run could not use the client. */
data class OfficialClientConditions(
    /** The device has a network that reaches the internet. */
    val network: Boolean,
    val connection: SteamConnection,
    /** GamePort itself has a living session with Steam, or could open one. */
    val sessionAlive: Boolean,
    /** Steam says another device plays with the account. */
    val takenElsewhere: Boolean,
    /** The account that is signed in is the one whose player turned the option on, and the option is not paused. */
    val allowed: Boolean,
) {
    /** Whether a failure then says something of the client. */
    val telling: Boolean get() = network && connection == SteamConnection.ONLINE && sessionAlive && !takenElsewhere && allowed
}

object OfficialClientRule {
    // The client gives the result of its first try, even when it was about to try again: one that passes says nothing of it.
    private val PASSING = SteamResults.TRANSIENT + SteamResults.SESSION_TAKEN

    /** What the player is told of a run without the client, whatever caused it, or null when there is nothing to tell: the option is off or paused for this account, or [reason] is not known. */
    fun toldOf(reason: String?, conditions: OfficialClientConditions): OfficialClientProblem? = OfficialClientProblem.entries.firstOrNull { it.code == reason }?.takeIf { conditions.allowed }

    /** What a run without the client is counted as, or null when it says nothing of the client: [reason] is one of [OfficialClientProblem], anything else is not known or is not the client's doing. */
    fun problemOf(reason: String?, result: Int, conditions: OfficialClientConditions): OfficialClientProblem? {
        val problem = OfficialClientProblem.entries.firstOrNull { it.code == reason && !it.local } ?: return null
        if (!conditions.telling || (problem == OfficialClientProblem.REFUSED && result in PASSING)) return null
        return problem
    }
}

/** A failure the player is to be told about. [due]: the run it happened in is over. */
@Serializable
data class OfficialClientNotice(val build: String, val at: Long, val due: Boolean = false)

/** A failure that waits to go to the relay. */
@Serializable
data class OfficialClientEvent(val appId: Int, val problem: String, val result: Int, val build: String, val at: Long)

/**
 * What became of the runs with Valve's own Steam client, as plain data so the rules are tested without a device: the games whose player is to be told that it did not connect, those who were
 * told, and what waits to be sent. A game is told about once, until something changes: a run where the client worked, the option chosen again, or another build of the client.
 */
@Serializable
data class OfficialClientBook(
    val notices: Map<Int, OfficialClientNotice> = emptyMap(),
    /** The build of the client each game was told about. */
    val told: Map<Int, String> = emptyMap(),
    /** The last build and day each game was reported for, failures and uncertain ends apart. */
    val reported: Map<String, String> = emptyMap(),
    val unsent: List<OfficialClientEvent> = emptyList(),
) {
    /** The client answered the game, or the player chose the option again: what was said of the runs before no longer holds. */
    fun cleared(appId: Int): OfficialClientBook = copy(notices = notices - appId, told = told - appId)

    /** A run failed. [day] is the day, YYYY-MM-DD, [send] false when the player shares nothing: at most one failure goes for a game, a build and a day. */
    fun failed(appId: Int, problem: OfficialClientProblem, result: Int, build: String, at: Long, day: String, send: Boolean): OfficialClientBook {
        val tell = !problem.uncertain && told[appId] != build && notices[appId]?.build != build
        val key = if (problem.uncertain) "$appId?" else "$appId"
        val report = send && reported[key] != "$build $day"
        return copy(
            notices = if (tell) notices + (appId to OfficialClientNotice(build, at)) else notices,
            reported = if (report) reported + (key to "$build $day") else reported,
            unsent = if (report) (unsent + OfficialClientEvent(appId, problem.code, result, build, at)).takeLast(MAX_UNSENT) else unsent,
        )
    }

    /** A run of the game is over: its player can be told. */
    fun runEnded(appId: Int): OfficialClientBook = notices[appId]?.takeIf { !it.due }?.let { copy(notices = notices + (appId to it.copy(due = true))) } ?: this

    /** The failures of runs whose end was never told ([playing]: the games that still run). */
    fun settled(now: Long, playing: Set<Int>): OfficialClientBook =
        notices.filter { (appId, notice) -> !notice.due && appId !in playing && now - notice.at !in 0..START_MS }.keys.fold(this) { book, appId -> book.runEnded(appId) }

    /** The games to tell about now, for the [build] of the client in use. */
    fun toTell(build: String): Set<Int> = notices.filterValues { it.due && it.build == build }.keys

    /**
     * The games to tell the player of [account] about now: those where the client would still be started. Someone else's choice, one that is off or one the console paused is not spoken of.
     * The window and the return of GamePort to the screen both ask this.
     */
    fun toTell(build: String, account: Long, settings: (Int) -> GameSettings, list: GameDefaultsList): Set<Int> =
        toTell(build).filterTo(mutableSetOf()) { OfficialSteamClient.runs(settings(it), account, it, list) }

    /** The player was told. */
    fun answered(appId: Int): OfficialClientBook = notices[appId]?.let { copy(notices = notices - appId, told = told + (appId to it.build)) } ?: this

    fun sent(event: OfficialClientEvent): OfficialClientBook = copy(unsent = unsent - event)

    /** What waited too long says nothing of the day it would be counted on. */
    fun withoutOld(now: Long): OfficialClientBook = unsent.filter { now - it.at in 0..KEEP_MS }.let { if (it.size == unsent.size) this else copy(unsent = it) }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val MAX_UNSENT = 20

        /** How long a failure can wait for a connection. */
        const val KEEP_MS = 24 * 60 * 60 * 1000L

        /** A game that just failed to get the client may not have said yet that it is on screen. */
        const val START_MS = 2 * 60 * 1000L

        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(text: String?): OfficialClientBook = runCatching { json.decodeFromString(serializer(), text.orEmpty()) }.getOrDefault(OfficialClientBook())
    }
}

/**
 * The message sent to the relay: only these fields (see the relay's README). [once] is not the number of the player's votes: it is made for one day and one build, so that the relay counts a
 * device once without being able to tell whose votes go with it, nor to follow it to the next day.
 */
data class OfficialClientMessage(val event: OfficialClientEvent, val appVersion: String, val device: String, val model: String, val codename: String, val once: String) {
    fun toJson(): String = buildJsonObject {
        put("v", 1)
        put("appId", event.appId)
        put("reason", event.problem)
        put("result", event.result)
        put("build", event.build)
        put("app", appVersion)
        put("device", device)
        if (model.isNotBlank()) put("model", model.trim())
        if (codename.isNotBlank()) put("codename", codename.trim())
        put("once", once)
    }.toString()
}
