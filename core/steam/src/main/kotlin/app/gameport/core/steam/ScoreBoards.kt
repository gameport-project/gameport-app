package app.gameport.core.steam

import app.gameport.core.model.AuthState
import app.gameport.core.steam.session.BoardAnswer
import app.gameport.core.steam.session.BoardRow
import app.gameport.core.steam.session.ScoreAnswer
import app.gameport.core.steam.session.SteamBoard
import app.gameport.core.steam.session.SteamSession
import app.gameport.core.steam.session.SteamSessionHolder
import app.gameport.core.steam.session.findBoard
import app.gameport.core.steam.session.readBoard
import app.gameport.core.steam.session.setScore
import `in`.dragonbra.javasteam.enums.EResult
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What came of a question about a leaderboard. */
sealed interface BoardOutcome<out T> {
    data class Done<T>(val value: T) : BoardOutcome<T>

    /** Steam has no board of this name for the game. */
    data object NoBoard : BoardOutcome<Nothing>

    /** Steam cannot be reached right now: to try again later. */
    data object Offline : BoardOutcome<Nothing>

    /** Steam answered and refused. */
    data class Refused(val reason: String) : BoardOutcome<Nothing>
}

/** A score a game gave for one of its boards. [make], [sort] and [display] say how to make the board when it does not exist; [method] is 1 to keep the best score, 2 to replace it. */
data class GameScore(
    val board: String,
    val make: Boolean,
    val sort: Int,
    val display: Int,
    val method: Int,
    val score: Int,
    val details: List<Int>,
)

/** A row as the game shows it. [name] is empty when Steam did not say it in time. */
data class NamedRow(val row: BoardRow, val name: String)

data class NamedRows(val entries: Int, val rows: List<NamedRow>)

/**
 * The leaderboards of games on Steam, read and written for the signed-in account the way the Steam client does it for a game. Only what the game itself reports is sent.
 */
@Singleton
class ScoreBoards @Inject constructor(
    private val auth: SteamAuthRepository,
    private val sessions: SteamSessionHolder,
) {
    /** The boards already found, by game and name: the number of a board never changes. */
    private val known = ConcurrentHashMap<Pair<Int, String>, SteamBoard>()

    /** The account of this device, or 0: known even before GamePort has reached Steam. */
    val account: Long get() = auth.knownAccount

    suspend fun find(appId: Int, name: String, make: Boolean, sort: Int, display: Int): BoardOutcome<SteamBoard> = withSession { find(it, appId, name, make, sort, display) }

    suspend fun send(appId: Int, score: GameScore): BoardOutcome<ScoreAnswer> = withSession { session ->
        when (val board = board(session, appId, score.board, score.make, score.sort, score.display)) {
            is BoardOutcome.Done -> session.setScore(appId, board.value.id, score.method, score.score, score.details).outcome()
            is BoardOutcome.NoBoard -> board
            is BoardOutcome.Offline -> board
            is BoardOutcome.Refused -> board
        }
    }

    suspend fun read(appId: Int, name: String, request: Int, from: Int, to: Int, users: List<Long>): BoardOutcome<NamedRows> = withSession { session ->
        when (val board = board(session, appId, name, make = false, sort = 0, display = 0)) {
            is BoardOutcome.Done -> when (val rows = session.readBoard(appId, board.value.id, request, from, to, users).outcome()) {
                is BoardOutcome.Done -> BoardOutcome.Done(NamedRows(rows.value.entries, named(session, rows.value.rows)))
                is BoardOutcome.NoBoard -> rows
                is BoardOutcome.Offline -> rows
                is BoardOutcome.Refused -> rows
            }
            is BoardOutcome.NoBoard -> board
            is BoardOutcome.Offline -> board
            is BoardOutcome.Refused -> board
        }
    }

    private suspend fun board(session: SteamSession, appId: Int, name: String, make: Boolean, sort: Int, display: Int): BoardOutcome<SteamBoard> =
        known[appId to name]?.let { BoardOutcome.Done(it) } ?: find(session, appId, name, make, sort, display)

    private suspend fun find(session: SteamSession, appId: Int, name: String, make: Boolean, sort: Int, display: Int): BoardOutcome<SteamBoard> {
        val found = session.findBoard(appId, name, make, sort, display).outcome()
        // Steam says a board does not exist either in words or with an empty number.
        if (found is BoardOutcome.Done && found.value.id == 0) return BoardOutcome.NoBoard
        if (found is BoardOutcome.Done) known[appId to name] = found.value
        return found
    }

    /** The names of the players in [rows]. The game waits for the board, so Steam is given little time; a name that comes later is there for the next reading. */
    private suspend fun named(session: SteamSession, rows: List<BoardRow>): List<NamedRow> {
        val accounts = rows.map { it.steamId and ACCOUNT_MASK }.distinct()
        accounts.chunked(NAMES_AT_ONCE).forEach(session::requestPersonaNames)
        withTimeoutOrNull(NAMES_WAIT_MS) { session.personaNames.first { names -> accounts.all { it in names } } }
        val names = session.personaNames.value
        return rows.map { NamedRow(it, names[it.steamId and ACCOUNT_MASK].orEmpty()) }
    }

    private suspend fun <T> withSession(block: suspend (SteamSession) -> BoardOutcome<T>): BoardOutcome<T> = withContext(Dispatchers.IO) {
        // The session is restored first: just after GamePort starts it is not there yet.
        val session = withTimeoutOrNull(SESSION_WAIT_MS) {
            runCatching { auth.restoreSession() }
            if (auth.authState.value !is AuthState.SignedIn || auth.offline.value) null else sessions.current.filterNotNull().first()
        } ?: return@withContext BoardOutcome.Offline
        runCatching { block(session) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else BoardOutcome.Offline }
    }

    private fun <T> BoardAnswer<T>.outcome(): BoardOutcome<T> = when (this) {
        is BoardAnswer.Given -> BoardOutcome.Done(value)
        is BoardAnswer.Refused -> when (result) {
            EResult.FileNotFound, EResult.NoMatch -> BoardOutcome.NoBoard
            in PASSING -> BoardOutcome.Offline
            else -> BoardOutcome.Refused("Steam answered $result")
        }
        BoardAnswer.Silent -> BoardOutcome.Offline
    }

    private companion object {
        const val ACCOUNT_MASK = 0xffffffffL
        const val SESSION_WAIT_MS = 4_000L
        const val NAMES_WAIT_MS = 1_500L
        const val NAMES_AT_ONCE = 100

        /** Refusals that say nothing of the score: the same question can get another answer later. */
        val PASSING = setOf(EResult.Busy, EResult.Timeout, EResult.ServiceUnavailable, EResult.TryAnotherCM, EResult.NoConnection, EResult.NotLoggedOn, EResult.RateLimitExceeded, EResult.LimitExceeded)
    }
}
