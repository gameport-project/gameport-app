package app.gameport.core.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpansionReleaseTest {
    private val release = "{\n\t\"project_version\": \"1.0.3.164050\",\n\t\"change_notes\": \"\"\n}"

    @Test
    fun `the version of the project is read from the file`() {
        assertEquals("1.0.3.164050", ExpansionRelease.projectVersion(release))
    }

    @Test
    fun `a file that names no version gives none`() {
        assertNull(ExpansionRelease.projectVersion("{}"))
        assertNull(ExpansionRelease.projectVersion("{\"project_version\": \"\"}"))
        assertNull(ExpansionRelease.projectVersion("not json"))
    }

    @Test
    fun `an APK of another build than its files is behind them`() {
        assertTrue(ExpansionRelease.apkBehindFiles("1.0.3.163837", release))
    }

    @Test
    fun `an APK of the same build as its files is left alone`() {
        assertFalse(ExpansionRelease.apkBehindFiles("1.0.3.164050", release))
    }

    @Test
    fun `nothing is known, nothing is done`() {
        assertFalse(ExpansionRelease.apkBehindFiles(null, release))
        assertFalse(ExpansionRelease.apkBehindFiles("1.0.3.163837", null))
        assertFalse(ExpansionRelease.apkBehindFiles("1.0.3.163837", "{}"))
    }
}
