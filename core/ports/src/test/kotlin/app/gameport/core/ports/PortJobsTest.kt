package app.gameport.core.ports

import android.content.ContextWrapper
import app.gameport.core.install.ForegroundWork
import app.gameport.core.install.UpdateGate
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PortJobsTest {
    private val gate = UpdateGate()
    private val foreground = ForegroundWork(ContextWrapper(null), gate)
    private val seen = CopyOnWriteArrayList<String>()

    /** What escapes every catch: on the device it closes GamePort. */
    private val escaped = CopyOnWriteArrayList<Throwable>()
    private val handler = kotlinx.coroutines.CoroutineExceptionHandler { _, e -> escaped += e }

    private fun jobs(dispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Unconfined) = PortJobs(
        CoroutineScope(SupervisorJob() + dispatcher + handler), foreground,
        onFailed = { id, e -> seen += "$id failed: ${PortInstaller.errorOf(e)}" }, onStopped = { seen += "$it stopped" },
    )

    @Test
    fun `whatever an install throws is a failure of the port and goes no further`() {
        val jobs = jobs()
        jobs.start("a") { throw IllegalStateException("the session is gone") }
        jobs.start("b") { throw IOException("write failed: ENOSPC (No space left on device)") }
        jobs.start("c") { throw NoRoomException() }
        jobs.start("d") { throw OutOfMemoryError() }
        assertEquals(listOf("a failed: UNEXPECTED", "b failed: NOT_ENOUGH_SPACE", "c failed: NOT_ENOUGH_SPACE", "d failed: UNEXPECTED"), seen)
        assertTrue(escaped.isEmpty())
        assertFalse(foreground.isRunning)
        assertTrue("it can be tried again", jobs.start("a") {})
    }

    @Test
    fun `a failure of one port leaves the work on another alone`() {
        val jobs = jobs()
        jobs.start("a") { awaitCancellation() }
        jobs.start("b") { error("no") }
        assertTrue(jobs.isActive("a"))
        assertEquals(UpdateGate.Blocker.GAMES_BUSY, gate.currentBlocker())
        jobs.stopAll()
        assertEquals("a stopped", seen.last())
        assertNull(gate.currentBlocker())
    }

    @Test
    fun `work stopped before it began is over, and GamePort is not busy for ever`() {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val held = java.util.concurrent.CountDownLatch(1)
        executor.execute { held.await() }
        val jobs = jobs(executor.asCoroutineDispatcher())
        jobs.start("a") { seen += "began" }
        jobs.stop("a")
        held.countDown()
        executor.shutdown()
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals(listOf("a stopped"), seen)
        assertFalse(foreground.isRunning)
    }

    @Test
    fun `one piece of work at a time for a port, and the next one follows its end`() {
        val jobs = jobs()
        jobs.start("a") { awaitCancellation() }
        assertFalse(jobs.start("a") { seen += "second" })
        jobs.stop("a")
        jobs.start("a", then = { seen += "then" }) { seen += "work" }
        assertEquals(listOf("a stopped", "work", "then"), seen)
    }
}
