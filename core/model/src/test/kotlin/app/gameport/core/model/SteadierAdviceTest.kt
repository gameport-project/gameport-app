package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SteadierAdviceTest {
    private val rates = listOf(72, 80, 90, 120)

    private fun run(median: Int, target: Int, samples: Int = 600) =
        RunStats(1680, 1760, 1680, 1760, median, median - 10, samples, target, 0, 0, -1, 0, samples)

    @Test
    fun `a game that stays under its rate is offered the highest rate it already reaches`() {
        assertEquals(72, RunRules.adviseSteadier(run(75, 90), listOf(72, 90, 120), false)?.rate)
        assertEquals(80, RunRules.adviseSteadier(run(80, 90), rates, false)?.rate)
        assertEquals(90, RunRules.adviseSteadier(run(95, 120), rates, false)?.rate)
    }

    @Test
    fun `with no rate it reaches only the image size is left`() {
        val advice = RunRules.adviseSteadier(run(55, 72), rates, false)
        assertEquals(55, advice?.median)
        assertNull(advice?.rate)
    }

    @Test
    fun `drops now and then say nothing, nor does a short run or a crash`() {
        assertNull(RunRules.adviseSteadier(run(72, 72), rates, false))
        assertNull(RunRules.adviseSteadier(run(87, 90), rates, false))
        assertNull(RunRules.adviseSteadier(run(75, 90, samples = 100), rates, false))
        assertNull(RunRules.adviseSteadier(run(75, 90), rates, true))
    }
}
