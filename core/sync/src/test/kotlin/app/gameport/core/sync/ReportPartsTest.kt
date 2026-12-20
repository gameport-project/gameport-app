package app.gameport.core.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportPartsTest {
    @Test
    fun `a failing part leaves the other parts in the zip`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.safePart("a.txt") { zip.textEntry("a.txt", "first") }
            zip.safePart("b.txt") { error("secret path /data/x") }
            zip.safePart("c.txt") { zip.textEntry("c.txt", "third") }
        }
        val files = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zin ->
            generateSequence { zin.nextEntry }.forEach { files[it.name] = zin.readBytes().toString(Charsets.UTF_8) }
        }
        assertEquals("first", files["a.txt"])
        assertEquals("third", files["c.txt"])
        assertEquals("(failed: IllegalStateException)", files["b.txt"])
    }

    @Test
    fun `the native files are named as the report documents them`() {
        assertEquals(listOf("ticket-trace.txt", "ticket-trace-prev.txt", "frame-counters.txt", "frame-counters-prev.txt"), NativeReportFiles.FILES.map { it.second })
        assertEquals(4, NativeReportFiles.FILES.map { it.first }.distinct().size)
    }
}
