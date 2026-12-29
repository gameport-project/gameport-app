package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppCrashStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private var clock = 1_000L

    /** A new process: the store is read again from the folder, as at a real start. */
    private fun store() = AppCrashStore(folder.root, now = { clock })

    private fun death(pid: Int, kind: String = "java", time: Long = ++clock) = AppDeath(pid, time, kind, "entry $kind $pid")

    private fun run(pid: Int, installedAt: Long = 1L, deaths: List<AppDeath> = emptyList()): Pair<AppCrashStore, Boolean> {
        clock += 10_000
        val store = store()
        return store to store.startRun(pid, installedAt, deaths)
    }

    /** A run that reached the home screen. */
    private fun healthy(pid: Int) = run(pid).first.apply { screenStarted(); homeReached() }

    @Test fun `an uncaught exception shows the window once`() {
        healthy(1).crashed(death(1))
        val (next, recovery) = run(2)
        assertFalse(recovery)
        assertTrue(next.claimWindow())
        assertFalse(next.claimWindow())
        next.windowClosed()
        assertFalse(run(3).first.claimWindow())
        assertTrue(store().history().contains("entry java 1"))
    }

    @Test fun `an ordinary kill shows nothing`() {
        healthy(1)
        val (next, recovery) = run(2)
        assertFalse(recovery)
        assertFalse(next.claimWindow())
        assertEquals("", next.history())
    }

    @Test fun `ends from before the log existed are ignored`() {
        clock = 50_000
        val (first, _) = run(1, deaths = listOf(death(9, "native", time = 100)))
        assertFalse(first.claimWindow())
    }

    @Test fun `an end Android recorded is taken once, even told again`() {
        healthy(1)
        val crash = death(1, "native")
        val (next, _) = run(2, deaths = listOf(crash))
        assertTrue(next.claimWindow())
        next.windowClosed()
        val (later, _) = run(3, deaths = listOf(crash))
        later.addDeaths(listOf(crash.copy(time = crash.time + 5)))
        assertFalse(later.claimWindow())
    }

    @Test fun `the handler and Android's record of the same crash make one entry`() {
        healthy(1).crashed(death(1))
        val (next, _) = run(2, deaths = listOf(death(1)))
        assertEquals(1, next.history().lines().count { it.startsWith("entry") })
    }

    @Test fun `a crash while the window is on the screen does not bring it back`() {
        healthy(1).crashed(death(1))
        val (second, _) = run(2)
        assertTrue(second.claimWindow())
        second.crashed(death(2))
        assertFalse(run(3).first.claimWindow())
    }

    @Test fun `a native crash while the window is on the screen does not bring it back either`() {
        healthy(1).crashed(death(1))
        run(2).first.claimWindow()
        val (third, _) = run(3)
        third.addDeaths(listOf(death(2, "native")))
        assertFalse(third.claimWindow())
    }

    @Test fun `two crashes before the home screen open the crash screen`() {
        run(1).first.crashed(death(1))
        val (second, first) = run(2)
        assertFalse(first)
        second.crashed(death(2))
        val (third, recovery) = run(3)
        assertTrue(recovery)
        third.claimRecovery(death(3, "startup"))
        assertFalse(third.claimWindow())
        // Drawn a second time: nothing more is written.
        third.claimRecovery(death(33, "startup"))
        assertFalse(third.history().contains("entry startup"))
        // Shown: the next start is a normal one.
        assertFalse(run(4).second)
    }

    @Test fun `a crash of the crash screen does not loop`() {
        run(1).first.crashed(death(1))
        run(2).first.crashed(death(2))
        val (third, _) = run(3)
        third.claimRecovery(death(3, "startup"))
        third.crashed(death(3))
        assertFalse(run(4).second)
    }

    @Test fun `native crashes only the system's log tells open the crash screen as soon as they happened`() {
        // As before Android 11: the log is searched for the processes asked about, the run just before included.
        val logged = { pids: Set<Int> ->
            val text = listOf(1, 2).joinToString("\n") { "${clock / 1000}.000 $it $it F libc    : Fatal signal 11 (SIGSEGV), pid $it (app.gameport)" }
            AppCrashReading.fromLog(text, pids).map { death(it.pid, "native", time = it.time) }
        }
        fun start(pid: Int): Pair<AppCrashStore, Boolean> {
            clock += 10_000
            val store = store()
            val recovery = store.startRun(pid, 1L, emptyList(), logged)
            store.screenStarted()
            return store to recovery
        }
        start(1)
        val (second, first) = start(2)
        assertFalse(first)
        assertTrue(second.history().contains("entry native 1"))
        val (third, recovery) = start(3)
        assertTrue(recovery)
        assertTrue(third.history().contains("entry native 2"))
    }

    @Test fun `the system's log is not asked after a run that reached the home screen`() {
        healthy(1)
        var asked = false
        store().startRun(2, 1L, emptyList()) { asked = true; emptyList() }
        assertFalse(asked)
    }

    @Test fun `without any error it takes three starts that never reach the home screen`() {
        run(1).first.screenStarted()
        run(2).first.screenStarted()
        val (third, two) = run(3)
        assertFalse(two)
        third.screenStarted()
        val (fourth, three) = run(4)
        assertTrue(three)
        fourth.claimRecovery(death(4, "startup"))
        assertTrue(fourth.history().contains("entry startup 4"))
    }

    @Test fun `runs that only answered a game do not count, and a successful start clears the count`() {
        run(1).first.screenStarted()
        run(2)
        run(3)
        run(4).first.screenStarted()
        assertFalse(run(5).second)
        healthy(6)
        run(7).first.screenStarted()
        run(8).first.screenStarted()
        assertFalse(run(9).second)
    }

    @Test fun `an update is not a failed start`() {
        run(1).first.screenStarted()
        run(2).first.screenStarted()
        run(3).first.screenStarted()
        assertFalse(run(4, installedAt = 2L).second)
    }

    @Test fun `a freeze that ends with the process shows the window`() {
        healthy(1).froze(death(1, "freeze"))
        assertTrue(run(2).first.claimWindow())
    }

    @Test fun `a freeze the app comes out of shows nothing but stays in the log`() {
        healthy(1).apply { froze(death(1, "freeze")); thawed(1) }
        val (next, _) = run(2)
        assertFalse(next.claimWindow())
        assertTrue(next.history().contains("answered again"))
    }

    @Test fun `only the last entries are kept`() {
        val (store, _) = run(1)
        repeat(5) { store.crashed(death(10 + it)) }
        assertEquals(AppCrashStore.MAX_REPORTS, store.history().lines().count { it.startsWith("entry") })
    }

    @Test fun `the last actions are those of the process, up to its end`() {
        val (store, _) = run(1)
        store.note(1, "page LibraryRoute\nsecond line")
        store.note(2, "other process")
        val end = clock
        clock += 60_000
        store.note(1, "too late")
        assertEquals("-0s page LibraryRoute", store().actionsBefore(1, end))
    }
}
