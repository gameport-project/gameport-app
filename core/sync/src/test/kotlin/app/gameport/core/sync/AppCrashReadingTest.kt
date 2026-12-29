package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCrashReadingTest {
    @Test fun `only crashes, freezes and fault signals are kept`() {
        assertEquals("java", AppCrashReading.kindOf(4, 0))
        assertEquals("native", AppCrashReading.kindOf(5, 0))
        assertEquals("anr", AppCrashReading.kindOf(6, 0))
        assertEquals("native", AppCrashReading.kindOf(2, 11))
        // Killed (9): a swipe, the system taking memory back.
        assertNull(AppCrashReading.kindOf(2, 9))
        // Exit by itself, low memory, asked by the user, force stop, package state change, update.
        for (reason in listOf(1, 3, 10, 11, 15, 16)) assertNull(AppCrashReading.kindOf(reason, 0))
    }

    private val log = """
        --------- beginning of crash
                1700000000.123  4200  4215 F libc    : Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0 in tid 4215 (RenderThread), pid 4200 (p.gameport.dev)
                1700000000.500  4300  4300 F DEBUG   : pid: 4200, tid: 4215, name: RenderThread  >>> app.gameport.dev <<<
                1700000000.501  4300  4300 F DEBUG   :     #00 pc 0001 libfoo.so
                1700000001.000  5100  5100 F libc    : Fatal signal 6 (SIGABRT) in tid 5100 (x), pid 5100 (other)
    """.trimIndent()

    @Test fun `a native crash of an earlier run is read from the system's log`() {
        val found = AppCrashReading.fromLog(log, setOf(4200)).single()
        assertEquals(4200, found.pid)
        assertEquals(1700000000123, found.time)
        assertEquals(3, found.lines.size)
        assertTrue(found.lines.last().contains("libfoo.so"))
        assertTrue(AppCrashReading.fromLog(log, setOf(1)).isEmpty())
    }

    @Test fun `the main thread is taken out of a freeze trace`() {
        val trace = "header\n\"main\" prio=5\n  at a.b(C.java:1)\n\n\"other\" prio=5\n"
        assertEquals("\"main\" prio=5\n  at a.b(C.java:1)", AppCrashReading.mainThread(trace))
    }
}

class AppCrashScrubbingTest {
    @Test fun `a stack trace stays readable and loses what identifies the player`() {
        val trace = """
            java.lang.IllegalStateException: no file /home/someone/a.txt for 76561198000000000, token=abcdefgh12345678, mail a.b@example.com, serial of Some Player
            	at app.gameport.core.sync.CloudProvider.call(CloudProvider.kt:140)
            	at android.os.Binder.execTransact(Binder.java:1021)
            Caused by: java.io.IOException: boom
        """.trimIndent()
        val out = ReportRedactor.clean(trace, listOf("Some Player"), strict = true)
        for (kept in listOf("IllegalStateException", "CloudProvider.call(CloudProvider.kt:140)", "Binder.java:1021", "Caused by: java.io.IOException: boom")) assertTrue(kept, out.contains(kept))
        for (gone in listOf("someone", "76561198000000000", "abcdefgh12345678", "a.b@example.com", "Some Player")) assertTrue(gone, !out.contains(gone))
    }
}
