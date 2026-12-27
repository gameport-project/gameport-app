package app.gameport.core.install

import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What tells that a download is going on, whoever started it: GamePort does not make its connection to Steam again meanwhile. */
class ForegroundWorkTest {
    private val gate = UpdateGate()
    private val work = ForegroundWork(ContextWrapper(null), gate)

    @Test
    fun `work goes on until the last of it ends, a port or a game`() {
        assertFalse(work.isRunning)
        work.begin()
        work.begin()
        work.end()
        assertTrue(work.isRunning)
        work.end()
        assertFalse(work.isRunning)
        work.end()
        work.begin()
        assertTrue("an end too many counts for nothing", work.isRunning)
    }

    @Test
    fun `GamePort does not update itself while a port or a game is worked on, and the screen stays on`() {
        work.begin()
        work.begin()
        work.end()
        assertEquals(UpdateGate.Blocker.GAMES_BUSY, gate.currentBlocker())
        assertTrue(work.busy.value)
        work.end()
        assertNull(gate.currentBlocker())
        assertFalse(work.busy.value)
    }
}
