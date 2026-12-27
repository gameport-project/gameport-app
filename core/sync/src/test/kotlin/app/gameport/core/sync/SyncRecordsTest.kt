package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncRecordsTest {
    @Test
    fun `the copy recorded for a game is that game's, whoever starts the sync`() {
        for (launch in listOf(true, false)) for (catchUp in listOf(true, false)) assertEquals(AskedCopy(10, leftBehind = false), askedCopy(10, 11, launch, catchUp))
    }

    @Test
    fun `a copy left behind is only synced when GamePort asks, never when it is played`() {
        assertEquals(AskedCopy(10, leftBehind = true), askedCopy(null, 10, launch = false, catchUp = true))
        assertNull(askedCopy(null, 10, launch = true, catchUp = true))
        assertNull(askedCopy(null, 10, launch = false, catchUp = false))
        assertNull(askedCopy(null, null, launch = false, catchUp = true))
    }

    @Test
    fun `a copy left behind never gets the records of the game`() {
        val held = Baseline(1, mapOf("a" to "1"))
        val left = LeftCopyRecords({ null }) { held }
        val chosen = recordsOf(AskedCopy(10, leftBehind = true), game = { throw AssertionError("the game's records") }, left = { left })
        assertSame(left, chosen)
        chosen.agree(7, SavePass.ANDROID, Baseline(2, emptyMap()))
        assertSame(held, chosen.agreed(7, SavePass.ANDROID))
        assertNull(chosen.waitingChoice(asked = true))
        assertFalse(chosen.asksPlayer)
        // The game's own copy gets its own.
        assertSame(left, recordsOf(AskedCopy(10, leftBehind = false), game = { left }, left = { throw AssertionError("not left behind") }))
    }

    /** The choice made on the page of the saves, and what a look makes of it. */
    private class Page(var waiting: Side?) {
        fun look(asked: Boolean) = choiceOf(asked, peek = { waiting }, take = { waiting.also { waiting = null } })
    }

    @Test
    fun `chosen, then played on - the progress made since is never replaced without a question`() {
        val agreed = Baseline(1, mapOf("a" to "old"))
        val steam = mapOf("a" to CloudFile("a", "a", "old", 1, 1))
        val played = mapOf("a" to LocalFile("a", "new", 1, 2))
        val page = Page(Side.CLOUD)
        // A look while the game is played: Steam's saves are not brought in then, and the choice is used up.
        assertEquals(Side.CLOUD, page.look(asked = false))
        assertNull(page.waiting)
        // The next looks and the next start know of no choice: what was played is sent.
        assertTrue(SyncPlanner.plan(played, steam, 1, agreed, page.look(asked = false)) is SyncAction.Upload)
    }

    @Test
    fun `asked before a copy is removed, a waiting choice is left to the next start`() {
        val cloud = Page(Side.CLOUD)
        assertEquals(Side.CLOUD, cloud.look(asked = true))
        assertEquals(Side.CLOUD, cloud.waiting)
        val local = Page(Side.LOCAL)
        assertNull(local.look(asked = true))
        assertEquals(Side.LOCAL, local.waiting)
        // The same for a copy left behind: nothing is sent over the saves that were chosen.
        assertEquals(Side.CLOUD, LeftCopyRecords({ Side.CLOUD }) { null }.waitingChoice(asked = true))
        assertNull(LeftCopyRecords({ Side.LOCAL }) { null }.waitingChoice(asked = true))
    }
}
