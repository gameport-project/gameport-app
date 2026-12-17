package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunStatsTest {
    private fun stats(
        recommended: Pair<Int, Int> = 0 to 0,
        image: Pair<Int, Int> = 0 to 0,
        median: Int = 72,
        low: Int = 70,
        samples: Int = 60,
        target: Int = 72,
        slowest: Int = 0,
        peak: Int = 1000,
        free: Int = 1600,
        startup: Int = 4,
        handedOver: Int = 60,
        given: Pair<Int, Int> = 0 to 0,
        spaceWarp: Int = RunStats.UNKNOWN,
    ) = RunStats(recommended.first, recommended.second, image.first, image.second, median, low, samples, target, slowest, peak, free, startup, handedOver, given.first, given.second, spaceWarp)

    /**
     * The report that began it: the image of an optimiser's "HD+" mode on a Quest 3, one image a second, and a hook that went quiet at 6 s of a run that lasted 41. The layer of that
     * time measured no frame; the image it drew is put here as a layer of today measures it.
     */
    private val beatTheBeats = stats(recommended = 2800 to 2933, image = 2800 to 2933, median = 1, low = 1, samples = 2, slowest = 2, peak = 825, free = 1680, startup = 3, handedOver = 6)

    @Test
    fun `a record is read back as it was written`() {
        val original = stats(recommended = 2064 to 2208, image = 1800 to 1900, median = 71, low = 55, samples = 90, slowest = 3, peak = 900, free = 2100, startup = 12, handedOver = 95, given = 1800 to 1904)
        assertEquals(original, RunStats.parse(original.write()))
        val unknown = original.copy(givenWidth = RunStats.UNKNOWN, givenHeight = RunStats.UNKNOWN)
        assertEquals(unknown, RunStats.parse(unknown.write()))
        val warped = original.copy(spaceWarp = 1)
        assertEquals(warped, RunStats.parse(warped.write()))
        assertTrue(RunStats.parse(warped.write())!!.usesSpaceWarp)
    }

    @Test
    fun `a record written before space warp was kept is still read, with it unknown`() {
        val old = RunStats.parse("2 2064 2208 1800 1900 71 55 90 72 3 900 2100 12 95 1800 1904")!!
        assertEquals(1800 to 1904, old.givenImage)
        assertEquals(RunStats.UNKNOWN, old.spaceWarp)
        assertFalse(old.usesSpaceWarp)
    }

    @Test
    fun `a game with space warp is read at the rate the screen shows, not the half it hands over`() {
        val warped = stats(median = 45, low = 38, target = 90, samples = 200, slowest = 0, spaceWarp = 1)
        assertEquals(90, warped.shownMedian)
        assertFalse(RunRules.slow(warped))
        // The same figures without space warp are a game at half of its rate.
        val plain = warped.copy(spaceWarp = 0)
        assertEquals(45, plain.shownMedian)
        assertNull(RunRules.adviseSteadier(warped, listOf(72, 90), crashed = false))
        assertNotNull(RunRules.adviseSteadier(plain, listOf(72, 90), crashed = false))
    }

    @Test
    fun `a record written before the given size was kept is still read, with the given size unknown`() {
        val old = RunStats.parse("1 2064 2208 1800 1900 71 55 90 72 3 900 2100 12 95")!!
        assertEquals(1800 to 1900, old.shownImage)
        assertEquals(RunStats.UNKNOWN, old.givenWidth)
        assertNull(old.givenImage)
        assertNull(old.ownImage)
    }

    @Test
    fun `a record of another version or shape is not read`() {
        val good = stats().write()
        assertNull(RunStats.parse(null))
        assertNull(RunStats.parse(""))
        assertNull(RunStats.parse("4 " + good.removePrefix("3 ")))
        // An old version's mark with the new number of values, and the reverse.
        assertNull(RunStats.parse("1 " + good.removePrefix("3 ")))
        assertNull(RunStats.parse("2 1 2 3 4 5 6 7 8 9 10 11 12 13"))
        assertNull(RunStats.parse("2 " + good.removePrefix("3 ")))
        assertNull(RunStats.parse("$good 5"))
        assertNull(RunStats.parse(good.substringBeforeLast(' ')))
        assertNull(RunStats.parse(good.replace("72", "seventy")))
    }

    @Test
    fun `what the hook hands over is taken only with the right number of values`() {
        val values = IntArray(RunStats.FIELDS) { it + 1 }
        assertEquals(1, RunStats.fromHandOver(values)?.recommendedWidth)
        assertEquals(13, RunStats.fromHandOver(values)?.handedOverSeconds)
        assertEquals(14 to 15, RunStats.fromHandOver(values)?.givenImage)
        assertEquals(16, RunStats.fromHandOver(values)?.spaceWarp)
        // A hook from before space warp was kept hands over fifteen: it is then unknown.
        assertEquals(RunStats.UNKNOWN, RunStats.fromHandOver(IntArray(RunStats.MID_FIELDS) { it + 1 })?.spaceWarp)
        // An older hook hands over thirteen: the given size is then unknown.
        val older = RunStats.fromHandOver(IntArray(RunStats.OLD_FIELDS) { it + 1 })
        assertEquals(13, older?.handedOverSeconds)
        assertEquals(RunStats.UNKNOWN, older?.givenWidth)
        assertNull(RunStats.fromHandOver(null))
        assertNull(RunStats.fromHandOver(IntArray(RunStats.FIELDS - 2)))
        assertNull(RunStats.fromHandOver(IntArray(RunStats.FIELDS + 1)))
    }

    @Test
    fun `the image shown is the one measured, never the recommended one in its place`() {
        assertEquals(1800 to 1900, stats(recommended = 2064 to 2208, image = 1800 to 1900).shownImage)
        assertNull(stats(recommended = 2064 to 2208).shownImage)
        assertNull(stats().shownImage)
    }

    @Test
    fun `the game's own image is the one measured in a run where no size was asked`() {
        assertEquals(2700 to 2700, stats(image = 2700 to 2700).ownImage)
        assertNull(stats(image = 2700 to 2700, given = 2160 to 2160).ownImage)
        assertNull(stats(image = 2700 to 2700, given = RunStats.UNKNOWN to RunStats.UNKNOWN).ownImage)
        assertNull(stats(recommended = 2160 to 2160).ownImage)
    }

    @Test
    fun `another size drawn is told past 1 percent of a side, and only when a size was chosen and a frame measured`() {
        // Escape Simulator: 100 % of a Pico 4 Ultra asked, its own scale of 1.25 drawn.
        assertEquals((2700 to 2700) to (2160 to 2160), RunRules.drewOtherThanChosen(stats(image = 2700 to 2700, given = 2160 to 2160)))
        assertEquals((2160 to 1900) to (2160 to 2160), RunRules.drewOtherThanChosen(stats(image = 2160 to 1900, given = 2160 to 2160)))
        // Unreal's rounding to 4 pixels, and anything within 1 %, is the chosen size.
        assertNull(RunRules.drewOtherThanChosen(stats(image = 2164 to 2164, given = 2162 to 2162)))
        assertNull(RunRules.drewOtherThanChosen(stats(image = 2181 to 2160, given = 2160 to 2160)))
        assertEquals((2182 to 2160) to (2160 to 2160), RunRules.drewOtherThanChosen(stats(image = 2182 to 2160, given = 2160 to 2160)))
        // Nothing chosen, nothing known, or no frame measured: nothing to tell.
        assertNull(RunRules.drewOtherThanChosen(stats(image = 2700 to 2700)))
        assertNull(RunRules.drewOtherThanChosen(stats(image = 2700 to 2700, given = RunStats.UNKNOWN to RunStats.UNKNOWN)))
        assertNull(RunRules.drewOtherThanChosen(stats(recommended = 2700 to 2700, given = 2160 to 2160)))
    }

    @Test
    fun `a share of the screen is rounded, not cut`() {
        assertEquals(125, RunRules.screenPercent(2700, 2160))
        // 2064 of 2160 is 95.6 %: 96, where cutting said 95.
        assertEquals(96, RunRules.screenPercent(2064, 2160))
        assertEquals(100, RunRules.screenPercent(2159, 2160))
        assertNull(RunRules.screenPercent(2700, null))
        assertNull(RunRules.screenPercent(0, 2160))
        assertNull(RunRules.screenPercent(2700, 0))
    }

    @Test
    fun `a frame rate needs enough seconds and a target to be said`() {
        assertTrue(stats(samples = 5).hasFrameRate)
        assertFalse(stats(samples = 4).hasFrameRate)
        assertFalse(stats(target = 0).hasFrameRate)
    }

    @Test
    fun `only the devices that were measured have a usual image`() {
        assertEquals(1680 to 1760, RunRules.usualImage("Quest 3"))
        assertEquals(1680 to 1760, RunRules.usualImage("Quest_3"))
        assertEquals(1680 to 1760, RunRules.usualImage(" quest 3 "))
        assertEquals(1920 to 1920, RunRules.usualImage("A9210"))
        assertNull(RunRules.usualImage("Quest 2"))
        assertNull(RunRules.usualImage("unknown"))
        assertNull(RunRules.usualImage(null))
    }

    @Test
    fun `the image of the beat the beats report is about 2,8 times the usual pixels, 167 percent of its size`() {
        val ratio = RunRules.pixelRatio(beatTheBeats, "Quest 3")!!
        assertEquals(2.78, ratio, 0.01)
        assertEquals(167, RunRules.scalePercent(beatTheBeats, "Quest 3"))
        assertTrue(RunRules.highResolution(beatTheBeats, "Quest 3"))
    }

    @Test
    fun `the usual image is not a high resolution, and nor is a little more`() {
        assertFalse(RunRules.highResolution(stats(image = 1680 to 1760), "Quest 3"))
        assertFalse(RunRules.highResolution(stats(image = 1900 to 2000), "Quest 3"))
        assertTrue(RunRules.highResolution(stats(image = 2600 to 2700), "Quest 3"))
        // A recommendation alone is not an image drawn.
        assertFalse(RunRules.highResolution(stats(recommended = 2600 to 2700), "Quest 3"))
    }

    @Test
    fun `the image the game drew is judged, not the one the runtime recommended`() {
        // A player's scale of 175 % raises the image, not the recommendation: the card must say so.
        val s = stats(recommended = 1920 to 1920, image = 3780 to 3780)
        assertTrue(RunRules.highResolution(s, "A9210"))
        // 196.9 %: rounded, not cut.
        assertEquals(197, RunRules.scalePercent(s, "A9210"))
        assertFalse(RunRules.highResolution(stats(recommended = 2600 to 2700, image = 1680 to 1760), "Quest 3"))
    }

    @Test
    fun `no resolution is judged for a device that is not known or a run that measured no image`() {
        assertNull(RunRules.pixelRatio(beatTheBeats, "Quest 2"))
        assertNull(RunRules.pixelRatio(stats(), "Quest 3"))
        assertNull(RunRules.scalePercent(stats(), "Quest 3"))
        assertFalse(RunRules.highResolution(beatTheBeats, "Quest 2"))
    }

    @Test
    fun `a stretch of slow seconds in a row, or a slow median over enough seconds, is a slow run`() {
        assertTrue(RunRules.slow(stats(slowest = RunRules.SLOW_STRETCH_SECONDS)))
        assertFalse(RunRules.slow(stats(slowest = RunRules.SLOW_STRETCH_SECONDS - 1)))
        assertTrue(RunRules.slow(stats(median = 30, samples = 30)))
        assertFalse(RunRules.slow(stats(median = 36, samples = 30)))
        // Too few seconds to say anything of a median.
        assertFalse(RunRules.slow(stats(median = 1, samples = 3, slowest = 3)))
    }

    @Test
    fun `a hook that goes quiet while the run goes on is a game that stopped answering`() {
        assertTrue(RunRules.stoppedAnswering(beatTheBeats, 41))
        assertTrue(RunRules.stoppedAnswering(stats(handedOver = 30), 45))
        assertFalse(RunRules.stoppedAnswering(stats(handedOver = 31), 45))
        // A short run, or a hook that never handed anything over, says nothing.
        assertFalse(RunRules.stoppedAnswering(stats(handedOver = 2), RunRules.MIN_RUN_SECONDS - 1))
        assertFalse(RunRules.stoppedAnswering(stats(handedOver = 0), 100))
    }

    @Test
    fun `the beat the beats run could not keep up`() {
        assertTrue(RunRules.couldNotKeepUp(beatTheBeats, 41))
    }

    @Test
    fun `a run that was killed while it ran fine is not one that could not keep up`() {
        assertFalse(RunRules.couldNotKeepUp(stats(median = 72, samples = 60, handedOver = 10), 120))
    }

    @Test
    fun `a short run, or one that printed no frame rate, is not judged`() {
        assertFalse(RunRules.couldNotKeepUp(stats(slowest = 12), RunRules.MIN_RUN_SECONDS - 1))
        assertFalse(RunRules.couldNotKeepUp(stats(median = 0, samples = 0, target = 0, slowest = 0, handedOver = 5), 100))
    }

    @Test
    fun `the advice is given for the beat the beats run`() {
        assertTrue(RunRules.adviseLowerResolution(beatTheBeats, 41, "Quest 3", chosenPercent = 0, crashed = false))
    }

    @Test
    fun `no advice after a crash, which explains the run by itself`() {
        assertFalse(RunRules.adviseLowerResolution(beatTheBeats, 41, "Quest 3", 0, crashed = true))
    }

    @Test
    fun `no advice to a player who already lowered the resolution, and one for a game's own or full resolution`() {
        assertFalse(RunRules.adviseLowerResolution(beatTheBeats, 41, "Quest 3", 75, false))
        assertFalse(RunRules.adviseLowerResolution(beatTheBeats, 41, "Quest 3", RunRules.ALREADY_LOWERED_PERCENT, false))
        assertTrue(RunRules.adviseLowerResolution(beatTheBeats, 41, "Quest 3", RunRules.ALREADY_LOWERED_PERCENT + 1, false))
        assertTrue(RunRules.adviseLowerResolution(beatTheBeats, 41, "Quest 3", 100, false))
    }

    @Test
    fun `no advice when the resolution is not high, whatever the game did`() {
        val normal = beatTheBeats.copy(imageWidth = 1680, imageHeight = 1760)
        assertFalse(RunRules.adviseLowerResolution(normal, 41, "Quest 3", 0, false))
        // Without a frame measured, nothing says the image was high: no advice.
        assertFalse(RunRules.adviseLowerResolution(beatTheBeats.copy(imageWidth = 0, imageHeight = 0), 41, "Quest 3", 0, false))
    }

    @Test
    fun `no advice for a device that was not measured`() {
        assertFalse(RunRules.adviseLowerResolution(beatTheBeats, 41, "Quest 2", 0, false))
        assertFalse(RunRules.adviseLowerResolution(beatTheBeats, 41, null, 0, false))
    }

    @Test
    fun `no advice when the run was slow but short`() {
        assertFalse(RunRules.adviseLowerResolution(beatTheBeats, 15, "Quest 3", 0, false))
    }

    @Test
    fun `a healthy run on a high resolution is not advised anything`() {
        val healthy = stats(recommended = 2800 to 2933, image = 2800 to 2933, median = 72, low = 70, samples = 120)
        assertTrue(RunRules.highResolution(healthy, "Quest 3"))
        assertFalse(RunRules.adviseLowerResolution(healthy, 150, "Quest 3", 0, false))
        assertNotNull(RunRules.scalePercent(healthy, "Quest 3"))
    }
}
