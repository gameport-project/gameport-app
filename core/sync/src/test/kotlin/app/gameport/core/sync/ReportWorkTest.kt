package app.gameport.core.sync

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportWorkTest {
    @Test fun aSendingDoesNotHoldBackAnotherGame() = runTest {
        val work = ReportWork()
        val stuck = CompletableDeferred<Unit>()
        launch { work.forGame(1) { work.step(1, ReportStep.Sending(0.5f)); stuck.await() } }
        var done = false
        launch { work.forGame(2) { done = true } }
        runCurrent()
        assertTrue(done)
        assertEquals(mapOf(1 to ReportStep.Sending(0.5f)), work.steps.value)
        stuck.complete(Unit)
        runCurrent()
        assertTrue(work.steps.value.isEmpty())
    }

    @Test fun theSameGameIsWorkedOnOneAtATime() = runTest {
        val work = ReportWork()
        val first = CompletableDeferred<Unit>()
        launch { work.forGame(1) { first.await() } }
        var second = false
        launch { work.forGame(1) { second = true } }
        runCurrent()
        assertFalse(second)
        first.complete(Unit)
        runCurrent()
        assertTrue(second)
    }

    @Test fun aSecondSendingWithLibrariesSaysItWaits() = runTest {
        val work = ReportWork()
        val first = CompletableDeferred<Unit>()
        launch { work.forGame(1) { work.withLibraries(1) { first.await() } } }
        launch { work.forGame(2) { work.withLibraries(2) {} } }
        runCurrent()
        assertEquals(ReportStep.Waiting, work.steps.value[2])
        first.complete(Unit)
        runCurrent()
        assertTrue(work.steps.value.isEmpty())
    }

    @Test fun aStalledUploadIsCut() {
        val cut = CountDownLatch(1)
        StallGuard(40) { cut.countDown() }.use { assertTrue(cut.await(2, TimeUnit.SECONDS)) }
    }

    @Test fun anUploadThatMovesIsLeftAlone() {
        val cut = CountDownLatch(1)
        StallGuard(2_000) { cut.countDown() }.use { guard ->
            repeat(5) { Thread.sleep(20); guard.moved() }
            assertEquals(1L, cut.count)
        }
    }
}
