package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamFramePluginStateTest {
    @Test
    fun `a vote says nothing for a game without the plugin, true when offered, false when carried and not offered`() {
        assertNull(SteamFramePluginState.NONE.vote)
        assertEquals(true, SteamFramePluginState.OFFERED.vote)
        assertEquals(false, SteamFramePluginState.AVAILABLE.vote)
    }

    @Test
    fun `only a game without the plugin has nothing to choose`() {
        assertFalse(SteamFramePluginState.NONE.carriesPlugin)
        assertTrue(SteamFramePluginState.AVAILABLE.carriesPlugin)
        assertTrue(SteamFramePluginState.OFFERED.carriesPlugin)
    }
}
