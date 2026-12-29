package app.gameport.core.steam.session

import android.os.SystemClock
import kotlinx.coroutines.delay

/**
 * A sign-in request by name and password at Steam and the connection it is looked at through, which are two things: the request lives at Steam, and a connection that was lost (the device slept, GamePort was
 * paused while the phone was in hand, the network changed) is made again with [reconnect] to go on with the same request.
 */
internal class OpenRequest(
    first: GuardRequest,
    private val reconnect: suspend (GuardRequest) -> GuardRequest,
    private val log: (String) -> Unit,
    private val pausesMs: List<Long>,
) {
    @Volatile var present: GuardRequest = first
        private set

    /** Steam answered the last look: a token that does not come is then not the fault of the connection. */
    var heard = false
        private set

    /** The connection was lost, and Steam has said nothing of the request since: when it is over, it ended meanwhile. */
    var unseen = false
        private set

    /** Goes on with the same request on a new connection. */
    suspend fun move() {
        log("a new connection is made for the same request")
        present = answered { reconnect(present) }
        unseen = true
    }

    /**
     * Looks at the request every [everyMs] until Steam gives the credentials. Without an answer it goes on, with growing pauses and new connections: [onTrouble] is told when that lasts, with
     * what Steam said if it said something, and when it is over. Only a refusal of Steam ends it, with its reason. These looks also keep the connection open: the library closes one that
     * received nothing for 30 seconds.
     */
    suspend fun follow(everyMs: Long, onTrouble: (lasting: Boolean, steamAnswer: String?) -> Unit = { _, _ -> }): StoredCredentials {
        var failures = 0
        // Of these, the ones in a row that call for a new connection.
        var silent = 0
        while (true) {
            try {
                if (!present.isAlive || silent >= FAILURES_BEFORE_MOVE) move()
                val credentials = present.poll()
                heard = true
                unseen = false
                if (failures > 0) log("Steam answers again")
                if (failures >= FAILURES_BEFORE_TROUBLE) onTrouble(false, null)
                failures = 0
                silent = 0
                if (credentials != null) return credentials
            } catch (e: NoSteamAnswerException) {
                heard = false
                failures++
                silent = if (e.needsConnection) silent + 1 else 0
                log("no answer from Steam ($failures in a row, ${e.result ?: "nothing said"}, connection ${if (present.isAlive) "open" else "lost"})")
                if (failures == FAILURES_BEFORE_TROUBLE) onTrouble(true, e.result?.name)
            }
            val pause = if (failures == 0) everyMs else pausesMs[(failures - 1).coerceAtMost(pausesMs.lastIndex)]
            val before = SystemClock.elapsedRealtime()
            delay(pause)
            val late = SystemClock.elapsedRealtime() - before - pause
            if (late > PAUSED_MS) log("nothing ran for ${late / 1_000} s: this device slept, or GamePort was paused")
        }
    }

    private companion object {
        const val FAILURES_BEFORE_MOVE = 2
        const val FAILURES_BEFORE_TROUBLE = 3
        const val PAUSED_MS = 5_000L
    }
}

/** The pauses between looks while Steam does not answer. */
internal val RETRY_PAUSES_MS = listOf(500L, 1_000L, 3_000L, 5_000L, 10_000L)
