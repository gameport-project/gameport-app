package app.gameport.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Why Valve's own Steam client was not used by a game, in the words the relay knows. [local]: it says nothing of the client itself, so the relay is not told. */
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
    /** The option is on for the game and the account that is signed in, and not paused. */
    val allowed: Boolean,
) {
    /** Whether a failure then says something of the client. */
    val telling: Boolean get() = network && connection == SteamConnection.ONLINE && sessionAlive && !takenElsewhere && allowed
}

object OfficialClientRule {
    // The client gives the result of its first try, even when it was about to try again: one that passes says nothing of it.
    private val PASSING = SteamResults.TRANSIENT + SteamResults.SESSION_TAKEN

    /** What a run without the client is counted as, or null when it says nothing of the client: [reason] is one of [OfficialClientProblem], anything else is not known or is not the client's doing. */
    fun problemOf(reason: String?, result: Int, conditions: OfficialClientConditions): OfficialClientProblem? {
        val problem = OfficialClientProblem.entries.firstOrNull { it.code == reason && !it.local } ?: return null
        if (!conditions.telling || (problem == OfficialClientProblem.REFUSED && result in PASSING)) return null
        return problem
    }
}

/** A failure that waits to go to the relay. */
@Serializable
data class OfficialClientEvent(val appId: Int, val problem: String, val result: Int, val build: String, val at: Long)

/** How many runs in a row of a game ended early or crashed with the client, with [build] (the client's and GamePort's). */
@Serializable
data class OfficialClientStrikes(val build: String, val count: Int)

/** A run that was given the client: the process of the game, when, and the build it was given for. */
@Serializable
data class OfficialClientStart(val pid: Int, val at: Long, val build: String)

/** How a process of a game ended, as the system recorded it. */
data class OfficialClientExit(val pid: Int, val at: Long, val crashed: Boolean)

/**
 * What became of the runs with Valve's own Steam client, as plain data so the rules are tested without a device: what waits to be sent, and the games the client is set aside for. The client
 * runs inside the game: one that ends the game cannot fall back during that run, so the next ones go without it, as with the option off.
 */
@Serializable
data class OfficialClientBook(
    /** The last build and day each game was reported for, failures and uncertain ends apart. */
    val reported: Map<String, String> = emptyMap(),
    val unsent: List<OfficialClientEvent> = emptyList(),
    val strikes: Map<Int, OfficialClientStrikes> = emptyMap(),
    /** The time of the last crash in the client taken into account for each game: the system hands the same one over again. */
    val crashes: Map<Int, Long> = emptyMap(),
    /** The last run of each game given the client, until it is known how it ended. */
    val starts: Map<Int, OfficialClientStart> = emptyMap(),
) {
    /** A run failed. [day] is the day, YYYY-MM-DD: at most one failure goes for a game, a build and a day. */
    fun failed(appId: Int, problem: OfficialClientProblem, result: Int, build: String, at: Long, day: String): OfficialClientBook {
        val key = if (problem.uncertain) "$appId?" else "$appId"
        if (reported[key] == "$build $day") return this
        return copy(reported = reported + (key to "$build $day"), unsent = (unsent + OfficialClientEvent(appId, problem.code, result, build, at)).takeLast(MAX_UNSENT))
    }

    /** A run that was given the client crashed soon after. */
    fun endedEarly(appId: Int, build: String): OfficialClientBook {
        val before = strikes[appId]?.takeIf { it.build == build }?.count ?: 0
        return copy(strikes = strikes + (appId to OfficialClientStrikes(build, before + 1)))
    }

    fun started(appId: Int, pid: Int, at: Long, build: String): OfficialClientBook = copy(starts = starts + (appId to OfficialClientStart(pid, at, build)))

    /** The run of the process [pid] ended in a way that needs no look at what the system recorded. */
    fun forgetStart(appId: Int, pid: Int): OfficialClientBook = if (starts[appId]?.pid != pid) this else copy(starts = starts - appId)

    /**
     * What the system recorded of the last run with the client, told by the next one. Only a crash soon after the start counts: a game closed from the system's menu or stopped for memory
     * says nothing of the client. Nothing of a run that ended before [since] (the last update of GamePort or of the game) or of another build is counted.
     */
    fun previousExits(appId: Int, exits: List<OfficialClientExit>, build: String, since: Long): OfficialClientBook {
        val start = starts[appId] ?: return this
        val exit = exits.firstOrNull { it.pid == start.pid && it.at >= start.at } ?: return this
        val looked = copy(starts = starts - appId)
        return when {
            start.build != build || exit.at < since -> looked
            exit.at - start.at >= EARLY_MS -> looked.heldUp(appId, build)
            exit.crashed -> looked.endedEarly(appId, build)
            else -> looked
        }
    }

    /** The system says that the run which ended at [at] crashed inside the client: once is enough. One from before [since], an update, is not this version's. */
    fun crashed(appId: Int, build: String, at: Long, since: Long = 0): OfficialClientBook =
        if (crashes[appId] == at || at < since) this else copy(strikes = strikes + (appId to OfficialClientStrikes(build, MAX_STRIKES)), crashes = crashes + (appId to at))

    /** A run with the client went on: what ended early before was not repeated. One already set aside stays so. */
    fun heldUp(appId: Int, build: String): OfficialClientBook = if (setAside(appId, build) || appId !in strikes) this else copy(strikes = strikes - appId)

    /** The player chose the option again: it is tried again. */
    fun chosenAgain(appId: Int): OfficialClientBook =
        if (appId !in strikes && appId !in starts) this else copy(strikes = strikes - appId, starts = starts - appId)

    fun setAside(appId: Int, build: String): Boolean = strikes[appId]?.let { it.build == build && it.count >= MAX_STRIKES } == true

    fun sent(event: OfficialClientEvent): OfficialClientBook = copy(unsent = unsent - event)

    /** What waited too long says nothing of the day it would be counted on. */
    fun withoutOld(now: Long): OfficialClientBook = unsent.filter { now - it.at in 0..KEEP_MS }.let { if (it.size == unsent.size) this else copy(unsent = it) }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val MAX_UNSENT = 20
        const val MAX_STRIKES = 2

        /** A process that ends this soon after it was given the session may have been ended by the client. */
        const val EARLY_MS = 30_000L

        /** How long a failure can wait for a connection. */
        const val KEEP_MS = 24 * 60 * 60 * 1000L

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
