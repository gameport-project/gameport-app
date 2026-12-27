package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RunChoicesTest {
    /** A Quest 2 at 200 % of its screen of 1832 by 1920: the case that reached the relay as "default". */
    private val large = RunChoices(7, "a.game", 10, 1_000, sizePercent = 200, sizeWidth = 3664, sizeHeight = 3840, refreshRate = 90)
    private val plain = RunChoices(7, "a.game", 11, 2_000)
    private fun stats(given: Pair<Int, Int>, drawn: Pair<Int, Int> = 3664 to 3840) =
        RunStats(1440, 1584, drawn.first, drawn.second, 72, 66, 300, 72, 0, 3100, 900, 12, 400, givenWidth = given.first, givenHeight = given.second)
    private fun figures(stats: RunStats, run: RunChoices?) = RunFigures.of(stats, run, soc = "", ramMb = 0, osBuild = "now", runSeconds = 400)

    @Test
    fun `a setting changed after the run changes nothing of what is said of it`() {
        // Nothing here knows the settings of the moment: the record of the run is all there is.
        val said = figures(stats(3664 to 3840), RunChoicesBook().started(large).of(10))
        assertEquals("custom" to 200, said.sizeMode to said.sizePercent)
    }

    @Test
    fun `two runs of the same game keep their own choices`() {
        val book = RunChoicesBook().started(large).started(plain)
        assertEquals("custom" to 200, book.of(10)!!.size(stats(3664 to 3840)))
        assertEquals("default" to 0, book.of(11)!!.size(stats(0 to 0, 1440 to 1584)))
        // A process started again to send the saves takes the place of none of them, and only a few are kept.
        assertEquals(large, book.started(plain.copy(pid = 12)).of(10))
        assertNull((20..30).fold(book) { all, pid -> all.started(plain.copy(pid = pid)) }.of(10))
        // The same number given again by the system is a new run.
        assertEquals(0, book.started(plain.copy(pid = 10)).of(10)!!.sizePercent)
        assertSame(book, book.started(plain.copy(pid = 0)))
    }

    @Test
    fun `the record outlives GamePort`() {
        val book = RunChoicesBook().started(large.copy(framePlugin = false, changed = setOf(RunChoices.HAND_TILT))).started(plain)
        assertEquals(book, RunChoicesBook.fromJson(book.toJson()))
        assertEquals(RunChoicesBook(), RunChoicesBook.fromJson("not a record"))
        assertEquals(RunChoicesBook(), RunChoicesBook.fromJson(null))
    }

    @Test
    fun `without a record only what was measured is said`() {
        assertNull(RunChoicesBook().started(large).of(0))
        assertNull(RunChoicesBook().started(large).of(99))
        val unknown = figures(stats(RunStats.UNKNOWN to RunStats.UNKNOWN), null)
        assertEquals("" to 0, unknown.sizeMode to unknown.sizePercent)
        assertEquals(3664 to 3840, unknown.drawnWidth to unknown.drawnHeight)
        assertFalse(unknown.toJson().containsKey("sizeMode"))
        assertFalse(unknown.toJson().containsKey("sharpening"))
        // A size the layer gave is a choice, whatever else is not known.
        assertEquals("custom" to 0, figures(stats(3664 to 3840), null).let { it.sizeMode to it.sizePercent })
        // Nothing given: nothing chosen, or a tool of the device. Not known which.
        assertEquals("", figures(stats(0 to 0), null).sizeMode)
    }

    @Test
    fun `what was measured wins over what was asked`() {
        assertEquals("custom" to 0, large.size(stats(2000 to 2096)))
        assertEquals("custom" to 0, plain.size(stats(3664 to 3840)))
        assertEquals("" to 0, large.size(stats(0 to 0)))
        // A hook from before the given size was handed over says nothing of it.
        assertEquals("custom" to 200, large.size(stats(RunStats.UNKNOWN to RunStats.UNKNOWN)))
        assertEquals("optimizer" to 0, plain.copy(optimized = true).size(stats(0 to 0)))
        assertEquals(90, large.context(60).refreshRate)
        assertEquals(0, large.withOutcome(RefreshOutcome(90, -1, listOf(72), 0, 0)).context(60).refreshRate)
        assertEquals(0, large.withOutcome(RefreshOutcome(90, 0, listOf(72, 90), 72, 72)).context(60).refreshRate)
        // The outcome of another choice says nothing of this run.
        assertSame(large, large.withOutcome(RefreshOutcome(120, -1, listOf(72), 0, 0)))
    }

    @Test
    fun `a choice that reaches the running game is marked, and no single value is said for the run`() {
        val run = plain.copy(sharpenFlags = 5, sharpening = "low", sharpenArea = 50, handTilt = "0,0,0")
        assertSame(run, run.live(5, "low", 50, "0,0,0"))
        assertEquals("low" to 50, run.sharpeningOfRun to run.sharpenAreaOfRun)
        val sharper = run.live(9, "high", 60, "0,0,0")
        assertEquals(setOf(RunChoices.SHARPENING), sharper.changed)
        assertEquals("" to 0, sharper.sharpeningOfRun to sharper.sharpenAreaOfRun)
        // Put back: the run still had both.
        assertEquals("", sharper.live(5, "low", 50, "0,0,0").sharpeningOfRun)
        val tilted = run.live(5, "low", 50, "10,0,0")
        assertEquals("low", tilted.sharpeningOfRun)
        assertEquals(setOf(RunChoices.HAND_TILT), tilted.changed)
        // The layer's own stop is what happened, and a sharpening that cannot be done is not said.
        assertEquals("stopped" to 0, run.copy(sharpenStopped = true).let { it.sharpeningOfRun to it.sharpenAreaOfRun })
        assertEquals("off", run.copy(sharpening = "off", sharpenArea = 0, sharpenStopped = true).sharpeningOfRun)
        assertEquals("", run.copy(sharpenUnavailable = true).sharpeningOfRun)
    }

    @Test
    fun `a run that crashed before it said it ran is still the last one`() {
        val worked = large.copy(app = "0.11.1", gameBuild = "1.0", patch = 15012)
        val spoken = LaunchRecord().running(worked.pid, 1_500)
        val before = RunChoicesBook().started(worked)
        assertEquals(worked, before.last(spoken))
        assertTrue(before.lastSpoke(spoken))
        // The game was updated and patched again, then died at its start: only its settings were asked for.
        val crashed = plain.copy(at = 9_000, app = "0.11.2", gameBuild = "2.0", patch = 15013)
        val book = before.started(crashed)
        assertEquals(crashed, book.last(spoken))
        assertFalse(book.lastSpoke(spoken))
        // However many times it dies, and when no run ever spoke.
        val again = (30..36).fold(book) { all, pid -> all.started(crashed.copy(pid = pid, at = 9_000L + pid)) }
        assertEquals(36, again.last(spoken)!!.pid)
        assertEquals(crashed, RunChoicesBook().started(crashed).last(LaunchRecord()))
        // A later run spoke but its settings could not be asked for: nothing older stands for it.
        val later = spoken.running(99, 20_000)
        assertNull(book.last(later))
        assertTrue(book.lastSpoke(later))
        assertNull(RunChoicesBook().last(spoken))

        // The report by hand after the crash: the new versions, and not the length of the run that worked.
        val day = "2026-12-27"
        val said = VerdictBook(lastRunSeconds = mapOf(7 to 312)).answered(7, Verdict.WORKS, "0.11.1", day, send = true, run = worked)
            .reportedProblem(7, "0.11.2", day, send = true, run = book.last(spoken), runSpoke = book.lastSpoke(spoken)).unsent().single()
        assertEquals("2.0" to 15013, said.run!!.gameBuild to said.run.patch)
        assertEquals("0.11.2", said.run.app)
        assertEquals(0, said.runSeconds)
        // The same when the game had already been said not to work.
        val failed = VerdictBook(lastRunSeconds = mapOf(7 to 312)).answered(7, Verdict.FAILS, "0.11.1", day, send = true, run = worked)
        assertEquals("2.0", failed.reportedProblem(7, "0.11.2", day, send = true, run = crashed, runSpoke = false).unsent().single().run!!.gameBuild)
        assertEquals(failed, failed.reportedProblem(7, "0.11.2", day, send = true, run = worked))
    }

    @Test
    fun `a start that died before it asked for its settings leaves the last run not known`() {
        val asked = LaunchChoice("", LaunchSource.NONE)
        val worked = large.copy(app = "0.11.1", gameBuild = "1.0")
        val book = RunChoicesBook().started(worked)
        val spoken = LaunchRecord().asked(asked, 900).running(worked.pid, 1_500)
        assertEquals(worked, book.last(spoken))
        // Started again: nothing is known until the game asks for its settings, which it may never do.
        val starting = spoken.asked(asked, 9_000)
        assertNull(book.last(starting))
        assertFalse(book.lastSpoke(starting))
        assertFalse(RunChoicesBook().lastSpoke(LaunchRecord().asked(asked, 9_000)))
        // It asks a moment after: known at once, and it has said nothing yet. In the same millisecond too.
        for (at in listOf(9_000L, 9_400L)) {
            val run = plain.copy(at = at)
            assertEquals(run, book.started(run).last(starting))
            assertFalse(book.started(run).lastSpoke(starting))
            assertEquals(run, book.started(run).last(starting.running(run.pid, 10_000)))
            assertTrue(book.started(run).lastSpoke(starting.running(run.pid, 10_000)))
        }
        // The running game brought back to the screen is the same run once it has said so.
        val back = starting.running(worked.pid, 9_100)
        assertEquals(worked, book.last(back))
        assertTrue(book.lastSpoke(back))

        // Reported by hand: neither the old build, nor the old length, nor the old version of GamePort.
        val day = "2026-12-27"
        for (first in listOf(Verdict.WORKS, Verdict.FAILS)) {
            val after = VerdictBook(lastRunSeconds = mapOf(7 to 312)).answered(7, first, "0.11.1", day, send = true, run = worked)
                .reportedProblem(7, "0.11.2", day, send = true, run = book.last(starting), runSpoke = book.lastSpoke(starting))
            val said = after.unsent().single()
            assertEquals(Verdict.FAILS, said.verdict)
            assertNull(said.run)
            assertEquals(0, said.runSeconds)
            assertEquals("0.11.2", after.games.getValue(7).askedFor)
        }
        // The same when the run of the first answer was not known either: its length goes.
        val unknown = VerdictBook(lastRunSeconds = mapOf(7 to 312)).answered(7, Verdict.FAILS, "0.11.1", day, send = true)
        assertEquals(0, unknown.reportedProblem(7, "0.11.2", day, send = true, runSpoke = false).unsent().single().runSeconds)
        assertEquals(unknown, unknown.reportedProblem(7, "0.11.2", day, send = true))
    }

    @Test
    fun `works only offline keeps the run it was said of when a problem is reported later`() {
        val offline = VerdictBook(lastRunSeconds = mapOf(7 to 312)).answered(7, Verdict.OFFLINE_ONLY, "0.11.1", "2026-12-27", send = true, run = large)
        assertEquals(offline, offline.reportedProblem(7, "0.11.2", "2026-12-28", send = true, run = plain, runSpoke = false))
        assertEquals(large, offline.reportedProblem(7, "0.11.2", "2026-12-28", send = true, run = null).unsent().single().run)
    }

    @Test
    fun `an answer keeps its own run, and another game or a later run does not touch it`() {
        val day = "2026-12-27"
        val book = VerdictBook(lastRunSeconds = mapOf(7 to 312)).answered(7, Verdict.WORKS, "0.11.1", day, send = true, run = large.copy(mapping = "long"))
            .answered(8, Verdict.FAILS, "0.11.1", day, send = true, run = RunChoices(8, "b.game", 20, 5_000, refreshRate = 72))
            .copy(lastRunSeconds = mapOf(7 to 5))
        val kept = VerdictBook.fromJson(book.toJson()).unsent().associateBy { it.appId }
        assertEquals(large, kept.getValue(7).run)
        assertEquals(312, kept.getValue(7).runSeconds)
        assertEquals(72, kept.getValue(8).run!!.refreshRate)
        // An answer kept by a version that knew nothing of the run.
        val old = VerdictBook.fromJson("""{"games":{"7":{"verdict":"works","sent":false,"steadiness":{"seconds":400,"held":300,"target":72,"figures":{"sizeMode":"custom","sizePercent":140,"sharpening":"low","drawnWidth":3664}}}}}""").unsent().single()
        assertNull(old.run)
        assertEquals(0, old.runSeconds)
        val figures = old.steadiness!!.figures!!
        assertEquals("" to 0, figures.let { it.sizeMode to it.sizePercent })
        assertEquals("", figures.sharpening)
        assertEquals(3664, figures.drawnWidth)
        assertTrue(old.steadiness.usable)
    }
}
