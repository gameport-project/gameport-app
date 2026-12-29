package app.gameport.core.sync

import android.content.Context
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import app.gameport.core.install.GameEventLog
import app.gameport.core.install.InstalledGames
import app.gameport.core.install.OfficialClientFiles
import app.gameport.core.model.OfficialClientBook
import app.gameport.core.model.OfficialClientConditions
import app.gameport.core.model.OfficialClientExit
import app.gameport.core.model.OfficialClientOff
import app.gameport.core.model.OfficialClientProblem
import app.gameport.core.model.OfficialClientRule
import app.gameport.core.settings.GameDefaults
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Follows the runs of the games given Valve's own Steam client: whether it was ready for the lobbies and the network of the game, and when it was not, whether that says something of the client
 * (the device had a network, GamePort's own session with Steam was up) or not. A game that crashes early twice in a row, or once inside the client, goes without it from then on (see
 * [OfficialClientBook]). Only the system's record of an end (Android 11 and later, read by the game at its next start) tells a crash from a game that was closed or stopped: before Android 11
 * no end is held against the client.
 * All of it happens aside: the game never waits for it, and the player is shown nothing.
 */
@Singleton
class OfficialClientRuns @Inject constructor(
    @ApplicationContext private val context: Context,
    private val files: OfficialClientFiles,
    private val store: OfficialClientStore,
    private val verdicts: GameVerdicts,
    private val auth: SteamAuthRepository,
    private val sessions: SteamSessionHolder,
    private val installed: InstalledGames,
    private val events: GameEventLog,
    private val decisions: PlayDecisions,
) {
    private class Start(val at: Long, val appId: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // The games that were just given the session, until it is known that they go on.
    private val starts = HashMap<String, Start>()

    /** Kept among the game's events, for a problem report. Never anything of the account. */
    private fun note(appId: Int, what: String) = events.note(appId, "Steam lobbies and network: $what")

    /** The game was not given the session: [why] is kept for a report. */
    fun refused(appId: Int, why: String) = note(appId, "the client asked for the session and got none ($why)")

    private fun appIdOf(packageName: String): Int? = installed.all().entries.firstOrNull { it.value == packageName }?.key

    /** When GamePort or the game [packageName] was last updated: what ended before is not held against what is there now. */
    private fun updatedAt(packageName: String): Long = listOf(context.packageName, packageName)
        .maxOf { runCatching { context.packageManager.getPackageInfo(it, 0).lastUpdateTime }.getOrDefault(0L) }

    /** How the game's last processes ended, told as it starts again. */
    fun previousExits(packageName: String, exits: List<OfficialClientExit>) {
        runCatching {
            val appId = appIdOf(packageName) ?: return
            val before = store.book.value.setAside(appId, files.trialBuild)
            store.update { it.previousExits(appId, exits, files.trialBuild, updatedAt(packageName)) }
            if (!before && store.book.value.setAside(appId, files.trialBuild)) note(appId, "set aside for this game after runs that crashed early")
        }.onFailure { Log.w(TAG, "$packageName: how its last run ended could not be looked at", it) }
    }

    /** The game was given the session, after [tookMs], and its process [pid] starts the client. [life] dies with it (see [LifeWatch]). */
    fun started(packageName: String, appId: Int, pid: Int, life: IBinder?, tookMs: Long) {
        store.update { it.started(appId, pid, System.currentTimeMillis(), files.trialBuild) }
        val start = Start(SystemClock.elapsedRealtime(), appId)
        synchronized(starts) { starts[packageName] = start }
        note(appId, "session given to the client, after $tookMs ms")
        val network = context.hasNetwork()
        runCatching {
            life?.linkToDeath({
                val open = synchronized(starts) { starts.remove(packageName, start) }
                // A launch the player cancelled ends the process without a word: that says nothing of the client.
                if (!open || decisions.wasQuitRecently(packageName)) return@linkToDeath
                val lived = SystemClock.elapsedRealtime() - start.at
                if (lived < OfficialClientBook.EARLY_MS) {
                    note(appId, "the game's process ended ${lived / 1000} s after the session was given")
                    judge(packageName, appId, OfficialClientProblem.ENDED_EARLY.code, 0, network)
                } else {
                    store.update { it.heldUp(appId, files.trialBuild).forgetStart(appId, pid) }
                }
            }, 0)
        }.onFailure { Log.w(TAG, "$packageName: its end cannot be followed", it) }
    }

    /** The game says whether the client is ready for it. One patched before gives no [reason], which is not counted. */
    fun ended(packageName: String, appId: Int, pid: Int, on: Boolean, reason: String?, result: Int) {
        val since = synchronized(starts) { starts[packageName] }?.let { ", ${SystemClock.elapsedRealtime() - it.at} ms after the session was given" }.orEmpty()
        if (on) {
            note(appId, "the official Steam client is ready$since")
            return
        }
        note(appId, "not used, the game keeps GamePort's own answers (${reason ?: "no reason given"}${if (result != 0) ", result $result" else ""})$since")
        // What follows is the game with GamePort's own handling: its end says nothing of the client.
        closed(packageName, pid)
        judge(packageName, appId, reason, result, context.hasNetwork())
    }

    /** The game says it closes: its end is not a crash. */
    fun closed(packageName: String, pid: Int) {
        // By the process: one GamePort started only to send saves closes too, and says nothing of the run before.
        appIdOf(packageName)?.let { appId -> store.update { it.forgetStart(appId, pid) } }
        val start = synchronized(starts) { starts.remove(packageName) } ?: return
        if (SystemClock.elapsedRealtime() - start.at >= OfficialClientBook.EARLY_MS) store.update { it.heldUp(start.appId, files.trialBuild) }
    }

    /** The system's trace of a native crash of the game [packageName], which ended at [at]: a crash inside the client sets it aside at once. */
    fun lookAtCrash(packageName: String, trace: ByteArray, at: Long) {
        scope.launch {
            runCatching {
                val appId = appIdOf(packageName) ?: return@runCatching
                val since = updatedAt(packageName)
                if (at < since) return@runCatching
                if (at == 0L || store.book.value.crashes[appId] == at || !CrashSummary.crashedIn(trace, CLIENT_FOLDER)) return@runCatching
                store.update { it.crashed(appId, files.trialBuild, at, since) }
                note(appId, "the game crashed inside the official Steam client: set aside for this game")
            }.onFailure { Log.w(TAG, "$packageName: its crash could not be read", it) }
        }
    }

    private fun judge(packageName: String, appId: Int, reason: String?, result: Int, network: Boolean) {
        scope.launch {
            runCatching {
                var why = reason
                var answer = result
                if (reason == NO_FILE) {
                    // A run can find the file still on its way: only a download that fails is counted.
                    files.downloadFailure()?.let {
                        answer = it
                        why = OfficialClientProblem.DOWNLOAD_FAILED.code
                        note(appId, "the client could not be downloaded from Valve (answer $it)")
                    }
                }
                val conditions = conditions(appId, network)
                val problem = OfficialClientRule.problemOf(why, answer, conditions)
                Log.i(TAG, "$packageName: the official Steam client was not used ($why, result $answer): ${if (problem != null) "counted" else "not counted, $conditions"}")
                if (problem != null && verdicts.share.value) store.update { it.failed(appId, problem, answer, files.build, System.currentTimeMillis(), LocalDate.now(ZoneOffset.UTC).toString()) }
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
            // A run set aside by the very failure judged here was still one with the client.
            allowed = files.offBecause(appId).let { it == null || it == OfficialClientOff.SET_ASIDE },
        )
    }

    internal companion object {
        private const val TAG = "GPSteamClient"

        /** The folder of a game where the client's library is, as a crash's trace names it. */
        private const val CLIENT_FOLDER = "/no_backup/steam-client/"

        /** What the hook says when GamePort gave it no file. */
        internal const val NO_FILE = "no_file"

        private const val SESSION_WAIT_MS = 20_000L
    }
}
