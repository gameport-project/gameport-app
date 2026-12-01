package app.gameport.core.install

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepairBuildTest {
    @Test
    fun `the same version name is the same build`() {
        assertTrue(RepairBuild.isSame("1.0.3.164050", "1.0.3.164050"))
    }

    @Test
    fun `another version name is another build, which has to be installed`() {
        assertFalse(RepairBuild.isSame("1.0.3.163837", "1.0.3.164050"))
    }

    @Test
    fun `a name that cannot be read leaves the repair as it was`() {
        assertTrue(RepairBuild.isSame(null, "1.0.3.164050"))
        assertTrue(RepairBuild.isSame("1.0.3.163837", null))
        assertTrue(RepairBuild.isSame("", "1.0.3.164050"))
        assertTrue(RepairBuild.isSame("1.0.3.163837", " "))
    }
}
