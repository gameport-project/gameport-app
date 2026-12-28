package app.gameport.feature.ports

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadLinesTest {
    @Test
    fun `a pre-release is said all along the download, with or without a speed`() {
        assertEquals("0%\nPre-release", downloadLines(0f, null, "Pre-release"))
        assertEquals("42% · 3 MB/s\nPre-release", downloadLines(0.42f, "3 MB/s", "Pre-release"))
        assertEquals("42% · 3 MB/s", downloadLines(0.42f, "3 MB/s", null))
        assertEquals("42%", downloadLines(0.42f, null, null))
    }
}
