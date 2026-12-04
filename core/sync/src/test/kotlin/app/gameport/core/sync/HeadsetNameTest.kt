package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class HeadsetNameTest {
    @Test
    fun `a Pico calls itself a Quest to a game that reads the Quest's controls`() {
        assertEquals(HeadsetName.QUEST, HeadsetName.shownTo("pico", "touch"))
    }

    @Test
    fun `the real name is kept whenever the game knows the device or reads another table`() {
        assertEquals("", HeadsetName.shownTo("pico", "native"))
        assertEquals("", HeadsetName.shownTo("pico", "frame"))
        assertEquals("", HeadsetName.shownTo("pico", null))
        assertEquals("", HeadsetName.shownTo("meta", "touch"))
        assertEquals("", HeadsetName.shownTo(null, "touch"))
    }
}
