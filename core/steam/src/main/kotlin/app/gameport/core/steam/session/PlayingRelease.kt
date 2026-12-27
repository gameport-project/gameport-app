package app.gameport.core.steam.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * When Steam is told that the account is no longer in a game: as the game leaves the screen, or a while after its last ticket when nothing holds it. [declared] is the game Steam was last told
 * of (0 for none), [tellNone] tells it there is none.
 */
internal class PlayingRelease(private val scope: CoroutineScope, private val declared: () -> Int, private val tellNone: suspend () -> Unit) {
    /** The game the player is playing right now, held for as long as it is on screen so Steam counts its time. */
    @Volatile var held = 0
        private set

    @Volatile private var later: Job? = null

    fun hold(appId: Int) {
        held = appId
        later?.cancel()
    }

    /** Released [tailMs] from now, unless a game is held by then. */
    fun later(tailMs: Long) {
        later?.cancel()
        later = scope.launch {
            delay(tailMs)
            if (held == 0) tellNone()
        }
    }

    /** [appId] is over. When Steam was told of another game since, the release that waits is that one's: it is left to come. */
    suspend fun release(appId: Int) {
        if (held == appId) held = 0
        if (declared() != appId) return
        later?.cancel()
        tellNone()
    }
}
