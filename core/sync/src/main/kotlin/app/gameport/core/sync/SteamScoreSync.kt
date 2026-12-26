package app.gameport.core.sync

import android.content.Context
import android.os.Bundle
import android.util.Log
import app.gameport.core.install.GameEventLog
import app.gameport.core.install.InstalledGames
import app.gameport.core.model.AuthState
import app.gameport.core.model.SteamConnection
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.BoardOutcome
import app.gameport.core.steam.GameScore
import app.gameport.core.steam.NamedRows
import app.gameport.core.steam.ScoreBoards
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.ScoreAnswer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gives the games the real leaderboards of Steam: a game's question comes from its hook (`board` of [CloudProvider]). It follows the option of the achievements, since both write what
 * the player did in a game to the account. A score is written to a file before it is sent and leaves it once Steam took it, so one made offline is not lost.
 */
@Singleton
class SteamScoreSync @Inject constructor(
    @ApplicationContext context: Context,
    private val installed: InstalledGames,
    private val settings: UserSettings,
    private val boards: ScoreBoards,
    private val auth: SteamAuthRepository,
    private val events: GameEventLog,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = File(context.filesDir, "pending-steam-scores.json")
    private val storeLock = Mutex()
    private val sendLock = Mutex()

    /** Raised when a score could not be sent, for it to be tried again even if the connection does not change. */
    private val left = MutableStateFlow(0)

    /** Sends what waits as soon as the account is signed in and Steam can be reached, then again from time to time until nothing of this account waits. */
    fun start() {
        scope.launch {
            // Nothing else may sign in when GamePort was started by a game.
            if (storeLock.withLock { load() }.isNotEmpty()) runCatching { auth.restoreSession() }
            combine(auth.connection, auth.authState, left) { connection, state, _ -> connection == SteamConnection.ONLINE && state is AuthState.SignedIn }.collectLatest { ready ->
                while (ready && !flush()) delay(AGAIN_MS)
            }
        }
    }

    /** The answer to what a game asks about one of its boards. `result` is `ok`, `none` (no such board on Steam), `off` (the player does not want it), or a reason to go on without Steam. */
    suspend fun answer(packageName: String, asked: Bundle): Bundle {
        if (!settings.sendAchievementsToSteam.value) return result("off")
        val appId = installed.all().entries.firstOrNull { it.value == packageName }?.key ?: return result("unknown")
        val name = asked.getString("name").orEmpty()
        if (name.isEmpty()) return result("unknown")
        val sort = asked.getInt("sort")
        val display = asked.getInt("display")
        return withTimeoutOrNull(ANSWER_MS) {
            when (asked.getString("ask")) {
                "find", "create" -> when (val found = boards.find(appId, name, asked.getString("ask") == "create", sort, display)) {
                    is BoardOutcome.Done -> result("ok").apply {
                        putInt("entries", found.value.entries)
                        putInt("sort", found.value.sort)
                        putInt("display", found.value.display)
                    }
                    else -> without(appId, name, "finding", found)
                }
                "read" -> when (val read = boards.read(appId, name, asked.getInt("request"), asked.getInt("from"), asked.getInt("to"), asked.getLongArray("users")?.toList().orEmpty())) {
                    is BoardOutcome.Done -> rows(read.value)
                    else -> without(appId, name, "reading", read)
                }
                "upload" -> {
                    val score = GameScore(name, asked.getBoolean("make"), sort, display, asked.getInt("method"), asked.getInt("score"), asked.getIntArray("details")?.toList().orEmpty())
                    upload(appId, score)
                }
                else -> result("unknown")
            }
        } ?: result("late")
    }

    private suspend fun upload(appId: Int, score: GameScore): Bundle {
        val account = boards.account.takeIf { it != 0L } ?: return result("offline")
        val mine = PendingScore(account, appId, score)
        storeLock.withLock { save(PendingScores.add(load(), mine)) }
        // Everything that waits for this board, in order, so that the answer tells the rank with all of it.
        var settled = false
        val sent = try { sendLock.withLock {
            var answer: BoardOutcome<ScoreAnswer>? = null
            for (waiting in storeLock.withLock { load() }.filter { it.sameBoard(mine) }) {
                val outcome = send(waiting)
                if (waiting == mine || outcome is BoardOutcome.Offline) answer = outcome
                if (outcome is BoardOutcome.Offline) break
            }
            settled = answer !is BoardOutcome.Offline
            answer
        } } finally {
            // Also when the time to answer the game ran out in the middle: what is left is tried again.
            if (!settled) left.value += 1
        } ?: return result("sent")
        return when (sent) {
            is BoardOutcome.Done -> result("ok").apply {
                putInt("entries", sent.value.entries)
                putBoolean("changed", sent.value.changed)
                putInt("rank", sent.value.rank)
                putInt("before", sent.value.rankBefore)
            }
            is BoardOutcome.NoBoard -> result("none")
            is BoardOutcome.Offline -> result("offline")
            is BoardOutcome.Refused -> result("refused")
        }
    }

    /** Sends a waiting score, and takes it out of the file once Steam has answered for good. */
    private suspend fun send(waiting: PendingScore): BoardOutcome<ScoreAnswer> {
        val outcome = boards.send(waiting.appId, waiting.score)
        val board = "'${waiting.score.board}'"
        when (outcome) {
            is BoardOutcome.Offline -> Log.i(TAG, "app ${waiting.appId}: the score for $board waits for Steam")
            is BoardOutcome.Done -> events.note(waiting.appId, "score sent to the Steam leaderboard $board" + if (outcome.value.changed) ", rank ${outcome.value.rank}" else ", the one there is better")
            is BoardOutcome.NoBoard -> events.note(waiting.appId, "score not sent: Steam has no leaderboard $board")
            is BoardOutcome.Refused -> events.note(waiting.appId, "Steam refused the score for $board: ${outcome.reason}")
        }
        // A newer score for the same board may have come meanwhile: that one stays.
        if (outcome !is BoardOutcome.Offline) storeLock.withLock { save(load().filterNot { it == waiting }) }
        return outcome
    }

    /** Sends what waits. False when some of it has to be tried again. */
    private suspend fun flush(): Boolean = sendLock.withLock {
        if (!settings.sendAchievementsToSteam.value) return@withLock true
        val account = boards.account
        // The scores of another account wait until it is signed in again.
        storeLock.withLock { load() }.filter { it.account == account }.none { send(it) is BoardOutcome.Offline }
    }

    private fun without(appId: Int, name: String, what: String, outcome: BoardOutcome<*>): Bundle = when (outcome) {
        is BoardOutcome.NoBoard -> result("none")
        is BoardOutcome.Refused -> {
            events.note(appId, "$what the Steam leaderboard '$name': ${outcome.reason}")
            result("refused")
        }
        else -> result("offline")
    }

    /** The rows go through a call between two apps, which holds less than a megabyte: a game that asks for thousands gets the first ones. */
    private fun rows(read: NamedRows): Bundle {
        var size = 0
        val rows = read.rows.takeWhile { size += ROW_BYTES + it.row.details.size * 4 + it.name.length * 2; size <= MOST_BYTES }
        return result("ok").apply {
            putInt("entries", read.entries)
            putLongArray("ids", rows.map { it.row.steamId }.toLongArray())
            putIntArray("ranks", rows.map { it.row.rank }.toIntArray())
            putIntArray("scores", rows.map { it.row.score }.toIntArray())
            putLongArray("ugcs", rows.map { it.row.ugc }.toLongArray())
            putStringArray("names", rows.map { it.name }.toTypedArray())
            putIntArray("detailCounts", rows.map { it.row.details.size }.toIntArray())
            putIntArray("details", rows.flatMap { it.row.details }.toIntArray())
        }
    }

    private fun result(text: String) = Bundle().apply { putString("result", text) }

    private fun load(): List<PendingScore> = runCatching {
        val array = JSONArray(store.takeIf { it.isFile }?.readText() ?: return emptyList())
        (0 until array.length()).map { index ->
            val one = array.getJSONObject(index)
            val details = one.getJSONArray("details")
            PendingScore(
                one.getLong("account"),
                one.getInt("appId"),
                GameScore(
                    one.getString("board"), one.getBoolean("make"), one.getInt("sort"), one.getInt("display"), one.getInt("method"), one.getInt("score"),
                    (0 until details.length()).map(details::getInt),
                ),
            )
        }
    }.getOrDefault(emptyList())

    private fun save(waiting: List<PendingScore>) {
        runCatching {
            if (waiting.isEmpty()) {
                store.delete()
                return
            }
            val array = JSONArray()
            for ((account, appId, score) in waiting) {
                array.put(
                    JSONObject().put("account", account).put("appId", appId).put("board", score.board).put("make", score.make).put("sort", score.sort)
                        .put("display", score.display).put("method", score.method).put("score", score.score).put("details", JSONArray(score.details)),
                )
            }
            // Put in place whole: GamePort can be stopped at any moment while a game runs.
            val aside = File(store.path + ".tmp")
            aside.writeText(array.toString())
            aside.renameTo(store)
        }.onFailure { Log.w(TAG, "the scores that wait could not be written", it) }
    }

    private companion object {
        const val TAG = "GPBoards"

        /** Under the time the game's side waits (12 seconds), so the game hears of it rather than giving up. */
        const val ANSWER_MS = 10_000L
        const val AGAIN_MS = 5 * 60_000L
        const val ROW_BYTES = 48
        const val MOST_BYTES = 500_000
    }
}
