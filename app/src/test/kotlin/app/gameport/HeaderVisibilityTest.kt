package app.gameport

import androidx.navigation.NavDestination
import org.junit.Assert.assertFalse
import org.junit.Test

/** Where the header of the app is left out, the pages keep their own back arrow and picture. */
class HeaderVisibilityTest {
    @Test
    fun `a guest has no header on any page`() {
        assertFalse(showsShell(signedIn = false, destination = NavDestination("composable")))
        assertFalse(showsShell(signedIn = false, destination = null))
    }
}
