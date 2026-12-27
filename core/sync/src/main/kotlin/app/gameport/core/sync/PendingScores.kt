package app.gameport.core.sync

import app.gameport.core.steam.GameScore

/** A score that waits for Steam: whose it is, and the game and board it is for. */
internal data class PendingScore(val account: Long, val appId: Int, val score: GameScore) {
    fun sameBoard(other: PendingScore) = account == other.account && appId == other.appId && score.board == other.score.board
}

internal object PendingScores {
    private const val REPLACE = 2

    /**
     * [waiting] with [new] added, in the order to send them. A score that replaces what is there drops all that waited for its board. Of the ones that only count when they are better, the
     * lowest and the highest wait: which way the board is sorted is only sure once Steam said it, and Steam keeps the right one of the two.
     */
    fun add(waiting: List<PendingScore>, new: PendingScore): List<PendingScore> {
        val (same, others) = waiting.partition { it.sameBoard(new) }
        if (new.score.method == REPLACE) return others + new
        val best = same.filter { it.score.method != REPLACE } + new
        val ends = listOf(best.minBy { it.score.score }, best.maxBy { it.score.score }).distinct()
        return others + same.filter { it.score.method == REPLACE } + ends
    }
}
