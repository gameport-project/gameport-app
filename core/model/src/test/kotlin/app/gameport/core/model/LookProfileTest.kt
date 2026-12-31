package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LookProfileTest {
    @Test
    fun `saved looks are read back as written`() {
        assertEquals(LookProfile.starting, LookProfile.decode(LookProfile.encode(LookProfile.starting)))
    }

    @Test
    fun `a broken line is left out`() {
        assertEquals(LookProfile.starting, LookProfile.decode("oops|true\n" + LookProfile.encode(LookProfile.starting)))
    }

    @Test
    fun `a name never holds what separates the fields`() {
        assertEquals("ab", LookProfile.of(" a|\nb ", DisplaySettings()).name)
    }

    @Test
    fun `applying a look keeps the rest of the settings`() {
        val applied = LookProfile.starting.first().applyTo(DisplaySettings(coverTitles = true))
        assertEquals(true, applied.coverTitles)
        assertEquals(90, applied.glassTransparency)
        assertEquals(LookProfile.CLEAR_GLASS, applied.profile)
    }
}
