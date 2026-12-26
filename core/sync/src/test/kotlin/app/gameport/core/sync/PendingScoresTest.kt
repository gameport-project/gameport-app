package app.gameport.core.sync

import app.gameport.core.steam.GameScore
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingScoresTest {
    private fun score(value: Int, method: Int = 1, sort: Int = 2, board: String = "b", account: Long = 1, appId: Int = 10) =
        PendingScore(account, appId, GameScore(board, false, sort, 1, method, value, listOf(value)))

    private fun List<PendingScore>.values() = map { it.score.score to it.score.method }

    private fun after(vararg scores: PendingScore) = scores.fold(emptyList<PendingScore>(), PendingScores::add).values()

    @Test
    fun `the lowest and the highest wait, whichever way the board is said to be sorted`() {
        assertEquals(listOf(5 to 1), after(score(5)))
        assertEquals(listOf(5 to 1), after(score(5), score(5)))
        // A race made offline, said to be highest first by mistake: the best time is not lost.
        assertEquals(listOf(90 to 1, 100 to 1), after(score(100), score(90), score(95)))
        assertEquals(listOf(80 to 1, 100 to 1), after(score(100), score(90), score(80)))
    }

    @Test
    fun `a score that replaces drops the earlier ones, and what is better comes after it`() {
        assertEquals(listOf(3 to 2), after(score(9), score(4), score(3, method = 2)))
        assertEquals(listOf(3 to 2, 2 to 1, 4 to 1), after(score(3, method = 2), score(4), score(2)))
        assertEquals(listOf(1 to 2), after(score(3, method = 2), score(4), score(1, method = 2)))
    }

    @Test
    fun `boards, games and accounts do not mix`() {
        var waiting = emptyList<PendingScore>()
        for (one in listOf(score(1), score(2, board = "c"), score(3, appId = 11), score(4, account = 2))) waiting = PendingScores.add(waiting, one)
        assertEquals(listOf(1, 2, 3, 4), waiting.map { it.score.score })
    }
}
