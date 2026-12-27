package app.gameport.core.sync

import android.content.Context
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import app.gameport.core.install.OfficialClientFiles
import app.gameport.core.model.AuthState
import app.gameport.core.model.OfficialClientConditions
import app.gameport.core.model.OfficialClientProblem
import app.gameport.core.model.OfficialClientRule
import app.gameport.core.model.OfficialSteamClient
import app.gameport.core.settings.GameDefaults
import app.gameport.core.settings.GameSettingsStore
import app.gameport.core.settings.GameVerdicts
import app.gameport.core.settings.OfficialClientStore
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.SteamSessionHolder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Follows the runs of the games whose player turned on Valve's own Steam client: whether it was ready for the lobbies and the network of the game, and when it was not, whether that says something of the client (the device had a network,
 * GamePort's own session with Steam was up) or not. All of it happens aside: the game never waits for it.
 */
@Singleton
class OfficialClientRuns @Inject constructor(
    @ApplicationContext private val context: Context,
    private val files: OfficialClientFiles,
    private val store: OfficialClientStore,
    private val settings: GameSettingsStore,
    private val gameDefaults: GameDefaults,
    private val verdicts: GameVerdicts,
    private val auth: SteamAuthRepository,
    private val sessions: SteamSessionHolder,
) {
    private class Start(val at: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // The games that were just given the session, until it is known that they go on.
    private val starts = HashMap<String, Start>()

    /** The games whose player is to be told that the client did not connect, as what decides it changes: the runs, the pause of the console, the account. */
    val toTell: Flow<Set<Int>> = combine(store.book, gameDefaults.lists, auth.authState) { _, _, _ -> toTellNow() }

    fun toTellNow(): Set<Int> = if (auth.authState.value !is AuthState.SignedIn) emptySet() else store.book.value.toTell(files.build, auth.knownAccount, settings::get, gameDefaults.list)

    /** The game was given the session and starts the client. [life] dies with its process (see [LifeWatch]). */
    fun started(packageName: String, appId: Int, life: IBinder?) {
        val start = Start(SystemClock.elapsedRealtime())
        synchronized(starts) { starts[packageName] = start }
        val network = context.hasNetwork()
        runCatching {
            life?.linkToDeath({
                val open = synchronized(starts) { starts.remove(packageName, start) }
                if (open && SystemClock.elapsedRealtime() - start.at < EARLY_MS) judge(packageName, appId, OfficialClientProblem.ENDED_EARLY.code, 0, network)
            }, 0)
        }.onFailure { Log.w(TAG, "$packageName: its end cannot be followed", it) }
    }

    /** The game says whether the client is ready for it. One patched before gives no [reason], which is not counted. */
    fun ended(packageName: String, appId: Int, on: Boolean, reason: String?, result: Int) {
        if (on) {
            store.update { it.cleared(appId) }
            return
        }
        // What follows is the game with GamePort's own handling: its end says nothing of the client.
        closed(packageName)
        judge(packageName, appId, reason, result, context.hasNetwork())
    }

    /** The game says it closes: its end is not a crash. */
    fun closed(packageName: String) {
        synchronized(starts) { starts.remove(packageName) }
    }

    private fun judge(packageName: String, appId: Int, reason: String?, result: Int, network: Boolean) {
        scope.launch {
            runCatching {
                var why = reason
                var answer = result
                if (reason == NO_FILE) {
                    // The first run after the option was turned on finds the file still on its way: the player is told so, only a download that fails is counted.
                    files.downloadFailure()?.let {
                        answer = it
                        why = OfficialClientProblem.DOWNLOAD_FAILED.code
                    }
                }
                val conditions = conditions(appId, network)
                val counted = OfficialClientRule.problemOf(why, answer, conditions) != null
                val told = OfficialClientRule.toldOf(why, conditions)
                Log.i(TAG, "$packageName: the official Steam client was not used ($why, result $answer): ${if (counted) "counted" else "not counted, $conditions"}")
                if (told != null) store.update { it.failed(appId, told, answer, files.build, System.currentTimeMillis(), LocalDate.now(ZoneOffset.UTC).toString(), send = verdicts.share.value && counted) }
            }.onFailure { Log.w(TAG, "$packageName: the run could not be judged", it) }
        }
    }

    private suspend fun conditions(appId: Int, network: Boolean): OfficialClientConditions {
        // GamePort's own session, opened again when it was only closed: it is what tells a client that no longer works from a Steam that cannot be reached.
        withTimeoutOrNull(SESSION_WAIT_MS) { runCatching { auth.restoreSession() } }
        val session = sessions.current.value
        return OfficialClientConditions(
            network = network,
            connection = auth.connection.value,
            sessionAlive = session?.isAlive == true,
            takenElsewhere = session?.playingElsewhere?.value != null,
            allowed = OfficialSteamClient.runs(settings.get(appId), auth.knownAccount, appId, gameDefaults.list),
        )
    }

    internal companion object {
        private const val TAG = "GPSteamClient"

        /** What the hook says when GamePort gave it no file. */
        internal const val NO_FILE = "no_file"

        /** A process that ends this soon after it was given the session may have been ended by the client. */
        private const val EARLY_MS = 30_000L
        private const val SESSION_WAIT_MS = 20_000L
    }
}
