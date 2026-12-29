package app.gameport.core.install

import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class EventLogTextTest {
    private val log = """
        2026-09-20 10:00:00 app=1 old entry
        2026-09-30 10:00:00 app=2 failed: boom
            at a.b.C.d(C.kt:1)
            at a.b.C.e(C.kt:2)
        2026-10-02 09:00:00 app=1 recent entry
    """.trimIndent() + "\n"

    private fun millis(date: String) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(date)!!.time

    @Test
    fun `entries older than the cutoff go with their stack lines`() {
        val kept = EventLogText.purgeOlderThan(log, millis("2026-10-01 00:00:00"))
        assertEquals("2026-10-02 09:00:00 app=1 recent entry\n", kept)
    }

    @Test
    fun `an entry keeps its stack lines when it is kept`() {
        val kept = EventLogText.purgeOlderThan(log, millis("2026-09-25 00:00:00"))
        assertEquals(
            "2026-09-30 10:00:00 app=2 failed: boom\n    at a.b.C.d(C.kt:1)\n    at a.b.C.e(C.kt:2)\n2026-10-02 09:00:00 app=1 recent entry\n",
            kept,
        )
    }

    @Test
    fun `forgetting a game drops its entries and nothing else`() {
        assertEquals("2026-09-20 10:00:00 app=1 old entry\n2026-10-02 09:00:00 app=1 recent entry\n", EventLogText.forget(log, 2))
    }

    @Test
    fun `reading a game gives only its entries`() {
        assertEquals("2026-09-30 10:00:00 app=2 failed: boom\n    at a.b.C.d(C.kt:1)\n    at a.b.C.e(C.kt:2)\n", EventLogText.entriesOf(log, 2))
    }

    @Test
    fun `an empty log stays empty`() {
        assertEquals("", EventLogText.purgeOlderThan("", 0L))
    }

    @Test
    fun `a line that says the version of GamePort is still read as the entry of its game`() {
        val text = "2026-10-02 09:00:00 app=7 gp=0.7.3 installed x\n2026-10-02 09:01:00 app=8 gp=0.7.3 installed y\n"
        assertEquals("2026-10-02 09:00:00 app=7 gp=0.7.3 installed x\n", EventLogText.entriesOf(text, 7))
    }

    @Test
    fun `the time of the last launch of a game is found, and only for that game`() {
        val log = "2026-10-15 09:00:00 app=1 gp=0.8.2 launch requested from GamePort: x/y\n" +
            "2026-10-15 09:30:00 app=2 gp=0.8.2 launch requested from GamePort: x/z\n" +
            "2026-10-15 10:00:00 app=1 gp=0.8.2 launch requested from GamePort: x/y\n" +
            "2026-10-15 10:05:00 app=1 gp=0.8.2 installed something\n"
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        assertEquals(format.parse("2026-10-15 10:00:00")!!.time, EventLogText.lastTimeOf(log, 1, "launch requested"))
        assertEquals(format.parse("2026-10-15 09:30:00")!!.time, EventLogText.lastTimeOf(log, 2, "launch requested"))
        assertEquals(null, EventLogText.lastTimeOf(log, 3, "launch requested"))
    }

    @Test
    fun `the last failure of a game is found after the version that wrote it`() {
        val log = """
            2026-12-08 19:00:37 app=1 gp=0.9.6 failed: Other(message=no space)
            2026-12-08 19:00:48 app=1 gp=0.9.6 failed: VersionConflict
                at a.b.C.d(C.kt:1)
            2026-12-08 19:01:00 app=1 gp=0.9.6 install requested
            2026-12-08 19:02:00 app=2 gp=0.9.6 failed: NoApk
        """.trimIndent()
        assertEquals("VersionConflict", EventLogText.lastMessageOf(log, 1, "failed: "))
        assertEquals("NoApk", EventLogText.lastMessageOf(log, 2, "failed: "))
        assertEquals(null, EventLogText.lastMessageOf(log, 3, "failed: "))
    }
}
