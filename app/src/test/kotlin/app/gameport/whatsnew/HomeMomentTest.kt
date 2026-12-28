package app.gameport.whatsnew

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeMomentTest {
    private val quiet = HomeMoment(homeReady = true, tour = false, newsOver = true, installing = false, focused = true)

    @Test
    fun `the window about the ports comes on a home with nothing else going on`() {
        assertTrue(quiet.quiet)
    }

    @Test
    fun `it waits for each of the others`() {
        assertFalse("another page, or a library still read", quiet.copy(homeReady = false).quiet)
        assertFalse("a guided tour", quiet.copy(tour = true).quiet)
        assertFalse("the news of the version, shown or not known yet", quiet.copy(newsOver = false).quiet)
        assertFalse("an install", quiet.copy(installing = true).quiet)
        assertFalse("a dialog, a menu or a question of the system", quiet.copy(focused = false).quiet)
    }
}
