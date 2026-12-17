package app.gameport.core.install

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EarlyPatchTest {
    @get:Rule
    val temp = TemporaryFolder()

    private var key: String? = "same"
    private var runs = 0
    private var fails = false
    private val early by lazy {
        EarlyPatch(CoroutineScope(SupervisorJob()), File(temp.root, "early"), keyFor = { key }) { input, output, _ ->
            runs++
            output.writeText("patched:" + input.readText())
            if (fails) error("no space")
        }
    }
    private val apk by lazy { temp.newFile("game.apk").apply { writeText("original") } }
    private val destination by lazy { File(temp.root, "out/game.apk") }

    private fun waitForThePatch() = runBlocking { withTimeout(5_000) { while (runs == 0) delay(10) } }

    private fun take(file: File = apk) = runBlocking { early.settle(file) && early.moveTo(file, destination) }

    @Test
    fun `a patch made during the download is handed over`() {
        early.offer(apk)
        assertTrue(take())
        assertEquals("patched:original", destination.readText())
    }

    @Test
    fun `nothing is handed over when no apk was offered`() {
        assertFalse(take())
    }

    @Test
    fun `a file that is not an apk is ignored`() {
        early.offer(temp.newFile("main.1.obb"))
        runBlocking { early.close() }
        assertEquals(0, runs)
    }

    @Test
    fun `an apk that does not qualify is ignored`() {
        key = null
        early.offer(apk)
        assertFalse(take())
        assertEquals(0, runs)
    }

    @Test
    fun `only the first apk is patched early`() {
        early.offer(apk)
        early.offer(temp.newFile("other.apk"))
        assertTrue(take())
        assertEquals(1, runs)
    }

    @Test
    fun `a patch that failed is not handed over and leaves nothing`() {
        fails = true
        early.offer(apk)
        assertFalse(take())
        assertFalse(destination.exists())
        assertFalse(File(temp.root, "early/patched").exists())
    }

    @Test
    fun `an apk that changed since it was patched is patched again`() {
        early.offer(apk)
        apk.writeText("original, then something else")
        assertFalse(take())
        assertFalse(destination.exists())
    }

    @Test
    fun `a patch told something else than what is true at the end is not used`() {
        early.offer(apk)
        waitForThePatch()
        key = "the download turned out to hold expansion files"
        assertFalse(take())
    }

    @Test
    fun `another apk than the one patched is not answered with it`() {
        early.offer(apk)
        assertFalse(take(temp.newFile("chosen.apk")))
    }

    @Test
    fun `waiting for a slow early patch does not block on the lock that patch needs`() = runBlocking {
        val lock = Mutex()
        val slow = EarlyPatch(CoroutineScope(SupervisorJob()), File(temp.root, "slow"), keyFor = { "same" }) { input, output, _ ->
            delay(300)
            lock.withLock { output.writeText(input.readText()) }
        }
        slow.offer(apk)
        val done = withTimeout(5_000) {
            val usable = slow.settle(apk)
            lock.withLock { usable && slow.moveTo(apk, destination) }
        }
        assertTrue(done)
    }

    @Test
    fun `a result that cannot be used takes no room any more`() {
        early.offer(apk)
        waitForThePatch()
        key = "something else"
        assertFalse(runBlocking { early.settle(apk) })
        assertFalse(File(temp.root, "early").exists())
    }

    @Test
    fun `closing removes everything, and nothing starts afterwards`() {
        early.offer(apk)
        runBlocking { early.close() }
        assertFalse(File(temp.root, "early").exists())
        early.offer(apk)
        assertFalse(File(temp.root, "early").exists())
    }
}
