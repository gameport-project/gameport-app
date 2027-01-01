package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Each reset puts back the settings of its own page, and only those. */
class DisplayResetTest {
    private val changed = DisplaySettings(coverTitles = !DisplaySettings().coverTitles, heroBanner = !DisplaySettings().heroBanner, showContinue = false)

    @Test
    fun `the names of the covers and of the banner are part of the look`() {
        val appearance = changed.withDefaultAppearance()
        assertEquals(DisplaySettings().coverTitles, appearance.coverTitles)
        assertEquals(DisplaySettings().heroBanner, appearance.heroBanner)
        assertEquals(false, appearance.showContinue)

        val home = changed.withDefaultHome()
        assertEquals(changed.coverTitles, home.coverTitles)
        assertEquals(changed.heroBanner, home.heroBanner)
        assertEquals(true, home.showContinue)
    }
}
