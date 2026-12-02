package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProblemRulesTest {
    @Test
    fun `a run that closes within seconds is noted as a short session`() {
        assertEquals(ProblemRules.AfterRun.NOTE_SHORT_SESSION, ProblemRules.afterRun(5_000, problemNoted = false))
        assertEquals(ProblemRules.AfterRun.NOTE_SHORT_SESSION, ProblemRules.afterRun(29_999, problemNoted = true))
    }

    @Test
    fun `a run that held on clears the problem noted before it`() {
        assertEquals(ProblemRules.AfterRun.CLEAR, ProblemRules.afterRun(30_000, problemNoted = true))
        assertEquals(ProblemRules.AfterRun.CLEAR, ProblemRules.afterRun(600_000, problemNoted = true))
    }

    @Test
    fun `a run of half a minute or more with nothing noted changes nothing`() {
        assertEquals(ProblemRules.AfterRun.NOTHING, ProblemRules.afterRun(45_000, problemNoted = false))
        assertEquals(ProblemRules.AfterRun.NOTHING, ProblemRules.afterRun(600_000, problemNoted = false))
    }

    @Test
    fun `a run that has drawn frames for half a minute shows the game works, one that has not does not`() {
        assertEquals(true, ProblemRules.runShowsItWorks(imageMeasured = true, handedOverSeconds = 30))
        assertEquals(false, ProblemRules.runShowsItWorks(imageMeasured = true, handedOverSeconds = 29))
        assertEquals(false, ProblemRules.runShowsItWorks(imageMeasured = false, handedOverSeconds = 120))
    }
}
