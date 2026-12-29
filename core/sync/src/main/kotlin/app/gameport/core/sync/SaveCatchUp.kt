package app.gameport.core.sync

import android.content.Context
import android.os.SystemClock
import app.gameport.core.install.InstalledGames
import app.gameport.core.install.SavesBeforeRemoval
import app.gameport.core.model.SavesProof
import app.gameport.core.model.SteamConnection
import app.gameport.core.steam.SteamAuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The games whose saves still have to be sent: the ones whose last sync could not be made (no connection, or it failed) or was cut, installed and
 * not on screen. The ones only their next start can settle are left to it. Pure, so it is easy to check.
 */
internal fun gamesToCatchUp(statuses: Map<Int, SyncStatus>, installed: Map<Int, String>, onScreen: (String) -> Boolean): List<String> =
    statuses.filterValues { it != SyncStatus.OK && it != SyncStatus.WAITING }.keys.sorted()
        .mapNotNull { installed[it] }
        .filterNot(onScreen)

/**
 * Sends the saves of a game played without a connection once Steam can be reached again, without waiting for the game to be started:
 * a player who plays offline, then goes to another device, would otherwise find the cloud behind. The saves are in the game's own
 * folder, which only the game can read, so the game's process is started briefly for its hook to send them (and for nothing else: the
 * account is not said to play it, no time is counted, and the game does not appear). The hook uses the sending that exists, which
 * never downloads and leaves a conflict for the player to decide when the game is next started.
 *
 * Only games with a sync that did not go through are touched, one at a time, so nothing happens when all is up to date.
 */
@Singleton
class SaveCatchUp @Inject constructor(
    @ApplicationContext context: Context,
    private val auth: SteamAuthRepository,
    private val syncStatus: SyncStatusStore,
    private val installed: InstalledGames,
    private val playtime: PlaytimeTracker,
    private val coordinator: CloudSyncCoordinator,
) : SavesBeforeRemoval {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val openAnswers = OpenAnswers()

    /** The call to the hook and the clock are Android's: a test puts its own. */
    internal var hook: CatchUpHook = ProviderCatchUpHook(context)
    internal var clock: () -> Long = SystemClock::elapsedRealtime
    internal var onScreen: (String) -> Boolean = { playtime.isOnScreen(it) }

    override suspend fun prove(appId: Int, packageName: String): SavesProof {
        coordinator.forgetProof(packageName)
        return askForProof(
            online = { auth.connection.value == SteamConnection.ONLINE },
            ask = {
                // Waited for a bounded time: the call itself cannot be cancelled.
                val sending = scope.async { lock.withLock { sendSaves(packageName, appId, look = true) } }
                withTimeoutOrNull(BEFORE_REMOVAL_WAIT_MS) { sending.await() } ?: false
            },
            proof = { coordinator.proofOf(packageName) },
        )
    }

    override fun isOnScreen(packageName: String): Boolean = playtime.isOnScreen(packageName)

    override fun isOpen(packageName: String): Boolean = playtime.isOpen(packageName) || openAnswers.isOpen(packageName, clock())

    /** Looks when GamePort starts, whoever started it (the look signs in by itself), and each time the connection to Steam comes back. */
    fun start() {
        scope.launch {
            runCatching { coordinator.lookOverSyncs() }
            auth.connection.collect { connection -> if (connection == SteamConnection.ONLINE) runDue() }
        }
    }

    /**
     * A game has just closed: what it could not send (its saves differ from the cloud's and the send did not go through) is sent from here.
     * Waits a little, the game's process is still ending.
     */
    fun afterClose() {
        scope.launch {
            delay(AFTER_CLOSE_DELAY_MS)
            if (auth.connection.value == SteamConnection.ONLINE) runDue() else connectIfDue()
        }
    }

    /** What waits is then sent by the look made when the connection comes. */
    private suspend fun connectIfDue() {
        if (auth.connection.value != SteamConnection.ONLINE && due().isNotEmpty()) runCatching { auth.restoreSession() }
    }

    private fun due() = gamesToCatchUp(syncStatus.statuses.value, installed.all(), onScreen)

    private suspend fun runDue() = lock.withLock {
        for ((index, packageName) in due().withIndex()) {
            // The connection may have gone again while the previous one was sent.
            if (auth.connection.value != SteamConnection.ONLINE) return@withLock
            if (index > 0) delay(PAUSE_BETWEEN_GAMES_MS)
            sendSaves(packageName)
        }
    }

    /**
     * True when the game's hook answered that it is done, which is no proof that Steam took the saves (see [prove]); false for a refusal, no answer or an error. [appId] is given for
     * a copy that may not be the one recorded for the game. [look]: the copy looks at Steam Cloud even when nothing changed since it last sent its saves (a game patched before this
     * was asked does not know it).
     */
    private fun sendSaves(packageName: String, appId: Int? = null, look: Boolean = false): Boolean {
        coordinator.requestCatchUp(packageName, appId)
        try {
            val answer = hook.catchUp(packageName, look)
            openAnswers.answered(packageName, answer?.open == true, clock())
            return answer?.done == true
        } finally {
            coordinator.finishCatchUp(packageName)
        }
    }

    private companion object {
        const val PAUSE_BETWEEN_GAMES_MS = 3_000L
        const val AFTER_CLOSE_DELAY_MS = 6_000L
        const val BEFORE_REMOVAL_WAIT_MS = 25_000L
    }
}
