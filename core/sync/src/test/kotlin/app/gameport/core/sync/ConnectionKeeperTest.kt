package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionKeeperTest {
    private val grace = 5_000L

    @Test
    fun `GamePort is quit once nothing uses it for the grace`() {
        assertTrue(isQuit(inUse = false, quitForMs = grace, graceMs = grace))
    }

    @Test
    fun `a screen or a game running means it is not quit`() {
        assertFalse(isQuit(inUse = true, quitForMs = 10 * grace, graceMs = grace))
    }

    @Test
    fun `a dialog of the system in front for a moment is not leaving`() {
        assertFalse(isQuit(inUse = false, quitForMs = grace - 1, graceMs = grace))
    }

    @Test
    fun `the connection is closed when quit and nothing is still being patched or synced`() {
        assertTrue(shouldRelease(quit = true, working = false))
        assertFalse(shouldRelease(quit = true, working = true))
        assertFalse(shouldRelease(quit = false, working = false))
    }

    @Test
    fun `closing a window that was open before they were followed does not count`() {
        // "Open GamePort" on the crash screen: the main window opens, then the crash screen closes.
        val windows = OpenWindows()
        assertTrue(windows.opened("main"))
        windows.closed("recovery")
        assertEquals(1, windows.count)
        windows.closed("main")
        assertEquals(0, windows.count)
    }
}
