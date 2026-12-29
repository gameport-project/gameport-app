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
        windows.destroyed("recovery", closedByPlayer = true)
        assertEquals(1, windows.count)
        windows.destroyed("main", closedByPlayer = true)
        assertEquals(0, windows.count)
    }

    @Test
    fun `a window the system put aside counts while a download goes on, and GamePort is quit once it ends`() {
        val windows = OpenWindows()
        assertTrue(windows.opened("main"))
        windows.destroyed("main", closedByPlayer = false)
        assertTrue(windows.inUse(working = true) { true })
        assertFalse("never built again", windows.inUse(working = false) { true })
        assertFalse(windows.inUse(working = true) { true })
        assertTrue("opened again, it is the first", windows.opened("main"))
    }

    @Test
    fun `a window put aside no longer counts when the player closes GamePort in the list of apps`() {
        val windows = OpenWindows()
        windows.opened("main")
        windows.destroyed("main", closedByPlayer = false)
        assertFalse(windows.inUse(working = true) { false })
    }

    @Test
    fun `a window the player closes is quitting, the last one only`() {
        val windows = OpenWindows()
        windows.opened("main")
        assertFalse(windows.opened("sync"))
        windows.destroyed("main", closedByPlayer = true)
        assertTrue(windows.inUse(working = false) { false })
        windows.destroyed("sync", closedByPlayer = true)
        assertFalse(windows.inUse(working = true) { true })
    }
}
