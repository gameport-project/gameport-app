package app.gameport.core.sync

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashForensicsTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private val tombstone = """
        12-10 12:14:53.250 26785 26967 F libc    : Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x1c in tid 26967 (Thread-3), pid 26785 (com.example.game)
        12-10 12:14:53.800 27001 27001 F DEBUG   : Abort message: 'something broke'
        12-10 12:14:53.801 27001 27001 F DEBUG   : backtrace:
        12-10 12:14:53.801 27001 27001 F DEBUG   :       #00 pc 000000000016da00  /data/app/~~x==/com.example.game-y==/lib/arm64/libUnreal.so (FRenderer::Draw(bool)+120) (BuildId: 0123456789abcdef0123456789abcdef01234567)
        12-10 12:14:53.801 27001 27001 F DEBUG   :       #01 pc 00000000000a1b2c  /apex/com.android.runtime/lib64/bionic/libc.so (abort+168)
        12-10 12:14:53.801 27001 27001 F DEBUG   :       #02 pc 0000000000000010  <anonymous:7ad1c000>
    """.trimIndent()

    @Test
    fun `frames carry the module, the relative address and the build id`() {
        val block = CrashForensics.blocks(tombstone).single()
        assertEquals(3, block.frames.size)
        val first = block.frames[0]
        assertEquals("libUnreal.so", first.module)
        assertEquals("16da00", first.pc)
        assertEquals("FRenderer::Draw(bool)+120", first.symbol)
        assertEquals("0123456789abcdef0123456789abcdef01234567", first.buildId)
        assertNull(block.frames[1].buildId)
        assertEquals("<anonymous:7ad1c000>", block.frames[2].module)
        assertEquals("abort+168", block.frames[1].symbol)
    }

    @Test
    fun `the fault and the abort message come with the stack`() {
        val block = CrashForensics.blocks(tombstone).single()
        assertEquals(11, block.fault!!.signal)
        assertEquals("SIGSEGV", block.fault!!.name)
        assertEquals("0x1c", block.fault!!.address)
        assertEquals("Thread-3", block.fault!!.thread)
        assertEquals("1 (SEGV_MAPERR)", block.fault!!.code)
        assertEquals("something broke", block.abort)
    }

    @Test
    fun `two crashes make two stacks and only the last are kept`() {
        val two = tombstone + "\n" + tombstone.replace("16da00", "999999") + "\n" + tombstone.replace("16da00", "888888")
        val blocks = CrashForensics.blocks(two)
        assertEquals(2, blocks.size)
        assertEquals("888888", blocks.last().frames[0].pc)
    }

    @Test
    fun `no stack in a log without a crash`() {
        assertTrue(CrashForensics.blocks("12-10 12:00:00.000 1 1 I Unity   : hello").isEmpty())
    }

    private val exits = "time=1765368893000 pid=26785 reason=CRASH_NATIVE status=0 importance=100 pss=1 rss=2 description=null\n" +
        "time=1765300000000 pid=100 reason=SIGNALED status=9 importance=125 pss=1 rss=2 description=stop\n"

    @Test
    fun `an exit is read with its fields`() {
        val read = CrashForensics.exits(exits)
        assertEquals(2, read.size)
        assertEquals("CRASH_NATIVE", read[0].reason)
        assertEquals(26785, read[0].pid)
        assertEquals("125", read[1].importance)
    }

    @Test
    fun `the silence before the end is taken from the log of the same process`() {
        // 1765368893000 ms is 2025-12-10 12:14:53 UTC.
        val log = "12-10 12:14:40.000 26785 26967 I Unity   : frame\n12-10 12:14:50.500 26785 26967 I Unity   : last\n12-10 12:14:52.000 99 99 I Other : another process"
        val end = CrashForensics.exits(exits).first()
        assertEquals(3L, CrashForensics.silenceSeconds(end, "", listOf(log), utc))
    }

    @Test
    fun `the silence is taken from the calls too, the later sign wins`() {
        val calls = "12:14:30 +10.0s pid=26785 log ok 100\n12:14:41 +21.0s pid=26785 log ok 100\n12:14:52 +5.0s pid=77 log ok 100\n"
        val end = CrashForensics.exits(exits).first()
        assertEquals(12L, CrashForensics.silenceSeconds(end, calls, emptyList(), utc))
    }

    @Test
    fun `nothing about the process gives no figure`() {
        assertNull(CrashForensics.silenceSeconds(CrashForensics.exits(exits).first(), "12:00:00 +1.0s pid=5 log ok 1", emptyList(), utc))
    }

    @Test
    fun `the file says why it holds no end when none was recorded`() {
        val text = CrashForensics.of("", "", null, mapOf("game-log-start.txt" to tombstone), "", utc)
        assertNotNull(text)
        assertTrue(text!!, text.contains("No end recorded by Android"))
        assertTrue(text, text.contains("BuildId: 0123456789abcdef0123456789abcdef01234567"))
        assertTrue(text, text.contains("fault address 0x1c"))
    }

    @Test
    fun `the same stack in two logs is told once`() {
        val text = CrashForensics.of(exits, "### time=1 pid=2 reason=ANR bytes=3\nline", null, mapOf("a.txt" to tombstone, "b.txt" to tombstone), "", utc)!!
        assertEquals(1, Regex("call stack printed in").findAll(text).count())
        assertTrue(text, text.contains("reason CRASH_NATIVE, status 0, importance 100"))
        assertTrue(text, text.contains("traces the system kept"))
    }

    @Test
    fun `nothing at all gives no file`() {
        assertNull(CrashForensics.of("", "", null, mapOf("x" to "just a log"), "", utc))
    }

    @Test
    fun `the redaction keeps a build id and drops a secret`() {
        val text = CrashForensics.of(exits, "", null, mapOf("a" to tombstone), "", utc)!!
        assertEquals(text, ReportRedactor.clean(text))
        assertEquals("ticket=[secret]", ReportRedactor.clean("ticket=ABCDEF0123456789"))
    }

    @Test
    fun `an end in early January reads a December line of the year before`() {
        // 2026-01-01 00:00:10 UTC
        val end = CrashForensics.Exit(1767225610000L, 42, "CRASH", "0", "100", "")
        val log = "12-31 23:59:50.000 42 42 I Unity   : last line"
        assertEquals(20L, CrashForensics.silenceSeconds(end, "", listOf(log), utc))
    }
}
