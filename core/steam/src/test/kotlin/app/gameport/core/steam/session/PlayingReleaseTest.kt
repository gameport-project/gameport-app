package app.gameport.core.steam.session

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayingReleaseTest {
    private var declared = 0
    private val told = AtomicInteger()

    /** Runs [steps], then waits for what they left to come. */
    private fun run(steps: suspend (PlayingRelease) -> Unit) = runBlocking {
        coroutineScope {
            steps(PlayingRelease(this, { declared }) { declared = 0; told.incrementAndGet() })
        }
    }

    @Test
    fun `releasing a game leaves the release of another one to come`() {
        run {
            declared = 20
            it.later(50)
            it.release(10)
            assertEquals(20, declared)
        }
        assertEquals(0, declared)
        assertEquals(1, told.get())
    }

    @Test
    fun `releasing the declared game does it at once, and once`() {
        run {
            declared = 10
            it.later(50)
            it.release(10)
            assertEquals(0, declared)
        }
        assertEquals(1, told.get())
    }

    @Test
    fun `a held game stays declared after its ticket, until it is released`() {
        run {
            declared = 10
            it.later(20)
            it.hold(10)
            delay(60)
            assertEquals(10, declared)
            it.release(10)
            assertEquals(0, it.held)
        }
        assertEquals(1, told.get())
    }
}
