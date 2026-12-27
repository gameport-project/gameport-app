package app.gameport.core.sync

import android.os.SystemClock
import android.util.Log
import app.gameport.core.install.InstalledGames
import app.gameport.core.model.PlaytimeMeter
import app.gameport.core.settings.PlaytimeStore
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.SteamSession
import app.gameport.core.steam.session.SteamSessionHolder
import app.gameport.core.steam.session.playtimeMinutes
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Follows the time each game is really on screen, from the signs the patched game sends (it came to
 * the screen, it is still there, it left). That time is added to the game's total on this device and,
 * when the player allows it, Steam is told the account is in the game for exactly as long, so its
 * time counts on the account. A device asleep or a game left behind sends nothing: nothing is counted.
 */
@Singleton
class PlaytimeTracker @Inject constructor(
    private val sessions: SteamSessionHolder,
    private val auth: SteamAuthRepository,
    private val installed: InstalledGames,
    private val store: PlaytimeStore,
    private val settings: UserSettings,
) {
    /** Told when a game has left for good (it did not come back after a short grace), and when one that was left comes back. */
    interface SessionListener {
        /** The game gave a sign of life ([paused]: it said it left the screen). */
        fun seen(packageName: String, paused: Boolean)

        fun over(packageName: String)

        fun back(packageName: String)
    }

    @Volatile var listener: SessionListener? = null

    private class Game(val appId: Int, val packageName: String, val meter: PlaytimeMeter = PlaytimeMeter()) {
        var steamHeld = false
        var release: Job? = null
        var processId = 0
    }

    /** The copies left under the old name of a game: no time is counted for them, but one that is played must not be removed. */
    private val unrecorded = UnrecordedCopies()

    /** The games whose process is there, of the ones that gave a witness of their life (see [LifeWatch]). */
    private val processes: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun processThere(packageName: String, there: Boolean) {
        if (there) processes.add(packageName) else processes.remove(packageName)
    }

    /** True while the game is on screen, only just left, or left open with its process still there: the player may go back to it. */
    fun isOpen(packageName: String): Boolean = packageName in processes || isActive(packageName)

    private val hand = OfficialClientHand()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val games = HashMap<String, Game>()
    private var watchdog: Job? = null

    /** The game came to the screen. */
    @Synchronized
    fun resumed(packageName: String, processId: Int = 0) {
        val game = gameOf(packageName) ?: return unrecorded.seen(packageName, now())
        game.release?.cancel()
        game.release = null
        game.meter.resumed(now())
        Log.i(TAG, "$packageName came to the screen")
        listener?.seen(packageName, paused = false)
        listener?.back(packageName)
        if (processId > 0) game.processId = processId
        holdOnSteam(game)
        startWatchdog()
    }

    private fun holdOnSteam(game: Game) {
        if (game.steamHeld || hand.has(game.packageName) || !settings.countPlaytimeOnSteam.value) return
        game.steamHeld = true
        scope.launch { withSession { it.holdPlaying(game.appId, game.processId) } }
    }

    /** Whether Valve's own client is in the game (see [OfficialClientHand]). */
    @Synchronized
    fun tellsSteamItself(packageName: String, itself: Boolean) {
        val game = (if (itself) gameOf(packageName) else games[packageName]) ?: return
        if (!hand.set(packageName, itself)) return
        if (itself && game.steamHeld) {
            game.steamHeld = false
            scope.launch { withSession { it.releasePlaying(game.appId) } }
        } else if (itself) {
            // A ticket of the run before keeps the game declared a few minutes: that ends now. A connection that is not there declares nothing, and is not opened for this.
            sessions.current.value?.let { session -> scope.launch { runCatching { session.releasePlaying(game.appId) } } }
        }
        if (!itself && game.meter.running) holdOnSteam(game)
    }

    @Synchronized
    fun tellsSteamItself(packageName: String): Boolean = hand.has(packageName)

    /** Whether a ticket of any kind may be asked of Steam for the game (see [OfficialClientHand.ticketAllowed]). */
    fun ticketAllowed(packageName: String, playsWithout: Boolean): Boolean = hand.ticketAllowed(packageName, playsWithout)

    /** The game is still on screen. */
    @Synchronized
    fun alive(packageName: String) {
        val game = gameOf(packageName) ?: return unrecorded.seen(packageName, now())
        val wasRunning = game.meter.running
        store.add(game.appId, game.meter.alive(now()))
        listener?.seen(packageName, paused = false)
        // GamePort restarted while the game ran: it picks the game up again where it is.
        if (!wasRunning) resumed(packageName)
    }

    /** The game left the screen (home button, headset taken off, screen off). A short grace covers a brief interruption. */
    @Synchronized
    fun paused(packageName: String) {
        unrecorded.left(packageName)
        val game = games[packageName] ?: return
        store.add(game.appId, game.meter.paused(now()))
        Log.i(TAG, "$packageName left the screen")
        listener?.seen(packageName, paused = true)
        scheduleRelease(game)
    }

    /** True while a game is on screen, still held on Steam, or only just left: GamePort has to stay connected for it. */
    @Synchronized
    fun hasActiveGame(): Boolean = games.values.any { it.meter.running || it.steamHeld || it.release?.isActive == true } || gameCalledRecently()

    @Volatile private var lastGameCall = 0L

    /**
     * A game spoke to GamePort (its ticket, its saves, its regular sign of life): its process is there, even when it does not come to the screen
     * (the headset is not worn yet). GamePort stays connected for it a minute after its last word.
     */
    fun gameCalled() {
        lastGameCall = now()
    }

    private fun gameCalledRecently() = lastGameCall != 0L && now() - lastGameCall < GAME_CALL_WINDOW_MS

    /** True while the game is there to go back to: on screen, still held on Steam, or only just left (a game that stopped is not). */
    @Synchronized
    fun isActive(packageName: String): Boolean = games[packageName]?.let { it.meter.running || it.steamHeld || it.release?.isActive == true } == true || unrecorded.isOnScreen(packageName, now())

    /** True while the game is on screen. */
    @Synchronized
    fun isOnScreen(packageName: String): Boolean = games[packageName]?.meter?.running == true || unrecorded.isOnScreen(packageName, now())

    /** True once the game said it left the screen and has not come back. */
    @Synchronized
    fun isPaused(packageName: String): Boolean = games[packageName]?.let { !it.meter.running } ?: false

    private fun gameOf(packageName: String): Game? {
        games[packageName]?.let { return it }
        val appId = installed.all().entries.firstOrNull { it.value == packageName }?.key ?: return null
        return Game(appId, packageName).also { games[packageName] = it }
    }

    private fun scheduleRelease(game: Game) {
        game.release?.cancel()
        game.release = scope.launch {
            delay(RELEASE_GRACE_MS)
            synchronized(this@PlaytimeTracker) { if (game.meter.running) return@launch }
            // Not back after the grace: the run is over, whether the game left the screen or simply stopped speaking (a game the system kills).
            listener?.over(game.packageName)
            if (game.steamHeld) {
                game.steamHeld = false
                withSession { it.releasePlaying(game.appId) }
            }
        }
    }

    /** A game that stopped talking without leaving: its stretch ends where it was last seen. */
    private fun startWatchdog() {
        if (watchdog?.isActive == true) return
        watchdog = scope.launch {
            while (true) {
                delay(WATCH_INTERVAL_MS)
                synchronized(this@PlaytimeTracker) {
                    games.values.filter { it.meter.isStale(now()) }.forEach { game ->
                        Log.i(TAG, "${game.packageName} stopped speaking")
                        game.meter.drop()
                        scheduleRelease(game)
                    }
                }
            }
        }
    }

    private suspend fun withSession(block: suspend (SteamSession) -> Unit) {
        runCatching { auth.restoreSession() }
        if (auth.offline.value) return
        val session = withTimeoutOrNull(SESSION_WAIT_MS) { sessions.current.filterNotNull().first() } ?: return
        runCatching { block(session) }.onFailure { Log.w(TAG, "could not tell Steam about the game", it) }
    }

    /** The total time Steam counts for [appId] on the account, in minutes, or null when it cannot be read now. */
    suspend fun steamMinutes(appId: Int): Int? {
        runCatching { auth.restoreSession() }
        if (auth.offline.value) return null
        val session = withTimeoutOrNull(SESSION_WAIT_MS) { sessions.current.filterNotNull().first() } ?: return null
        return runCatching { session.playtimeMinutes(appId) }.getOrNull()
    }

    private fun now() = SystemClock.elapsedRealtime()

    private companion object {
        const val TAG = "GPPlaytime"
        const val RELEASE_GRACE_MS = 15_000L
        const val GAME_CALL_WINDOW_MS = 60_000L
        const val WATCH_INTERVAL_MS = 30_000L
        const val SESSION_WAIT_MS = 10_000L
    }
}

/** Which copies GamePort has no record of are on screen, from their signs of life (one every 30 seconds): a copy that stops speaking is gone after a few missed ones. */
internal class UnrecordedCopies {
    private val lastSeen = HashMap<String, Long>()

    @Synchronized
    fun seen(packageName: String, now: Long) {
        lastSeen[packageName] = now
    }

    @Synchronized
    fun left(packageName: String) {
        lastSeen.remove(packageName)
    }

    @Synchronized
    fun isOnScreen(packageName: String, now: Long): Boolean = lastSeen[packageName]?.let { now - it < SILENCE_MS } == true

    private companion object {
        const val SILENCE_MS = 90_000L
    }
}
