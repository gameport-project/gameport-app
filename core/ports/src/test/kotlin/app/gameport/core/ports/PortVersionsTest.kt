package app.gameport.core.ports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortVersionsTest {
    @Test
    fun `the tag of the release is said without its v`() {
        assertEquals("1.3", availableVersion("v1.3", "1.2"))
        assertEquals("2024-05-01", availableVersion("2024-05-01", null))
    }

    @Test
    fun `nothing is said of a tag that is not a newer version`() {
        assertNull(availableVersion(null, "1.2"))
        assertNull(availableVersion("latest", "1.2"))
        assertNull(availableVersion("v1.2", "1.2"))
    }
}
