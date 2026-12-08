package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceTuningTest {
    @Test
    fun `the first choice of each setting leaves the graphics as they are`() {
        assertEquals(0, PerformanceTuning.DEFAULT_RESOLUTION)
        assertEquals(0, GameSettings().refreshRate)
        assertEquals(-1, PerformanceTuning.LEVELS.first())
        val untouched = GameSettings()
        assertEquals(0, untouched.resolutionPercent)
        assertEquals(0, untouched.refreshRate)
        assertEquals(-1, untouched.cpuLevel)
        assertEquals(-1, untouched.gpuLevel)
    }

    @Test
    fun `a stored value that is not one of the choices means no choice was made`() {
        assertEquals(0, PerformanceTuning.resolution(333))
        assertEquals(80, PerformanceTuning.resolution(80))
        assertEquals(0, PerformanceTuning.refreshRate(7))
        assertEquals(0, PerformanceTuning.refreshRate(9000))
        assertEquals(72, PerformanceTuning.refreshRate(72))
        assertEquals(144, PerformanceTuning.refreshRate(144))
        assertEquals(-1, PerformanceTuning.level(12))
        assertEquals(75, PerformanceTuning.level(75))
    }

    @Test
    fun `the resolution runs from 50 to 200 percent by 5, or stays on the default`() {
        assertEquals(0, PerformanceTuning.resolution(0))
        assertEquals(50, PerformanceTuning.resolution(50))
        assertEquals(70, PerformanceTuning.resolution(70))
        assertEquals(135, PerformanceTuning.resolution(135))
        assertEquals(200, PerformanceTuning.resolution(200))
        assertEquals(0, PerformanceTuning.resolution(45))
        assertEquals(0, PerformanceTuning.resolution(72))
        assertEquals(0, PerformanceTuning.resolution(205))
        assertEquals(true, PerformanceTuning.CUSTOM_START in PerformanceTuning.MIN_RESOLUTION..PerformanceTuning.MAX_RESOLUTION)
    }

    @Test
    fun `the size of the image follows the choice, even and within the limits`() {
        assertEquals(2160 to 2160, PerformanceTuning.scaledSizes(2160, 2160, 100))
        assertEquals(3240 to 3240, PerformanceTuning.scaledSizes(2160, 2160, 150))
        assertEquals(1080 to 1080, PerformanceTuning.scaledSizes(2160, 2160, 50))
        assertEquals(2700 to 2700, PerformanceTuning.scaledSizes(2160, 2160, 125))
        assertEquals(4320 to 4320, PerformanceTuning.scaledSizes(2160, 2160, 200))
    }

    @Test
    fun `a screen that is not square keeps its proportions, also when the limit is reached`() {
        assertEquals(2064 to 2208, PerformanceTuning.scaledSizes(2064, 2208, 100))
        assertEquals(3096 to 3312, PerformanceTuning.scaledSizes(2064, 2208, 150))
        // 200 % makes 4128 by 4416, the largest side the limit allows.
        assertEquals(4128 to 4416, PerformanceTuning.scaledSizes(2064, 2208, 200))
        // A screen larger than any known one is brought back in proportion so the largest side is the limit.
        assertEquals(4416, PerformanceTuning.scaledSizes(2300, 2300, 200).first)
    }

    @Test
    fun `the size asked is a multiple of 4 on each side, so Unreal draws it to the pixel`() {
        // 105 % of 2160 is 2268, 85 % is 1836, 115 % of 2064 is 2373.6: brought to the nearest multiple of 4.
        assertEquals(2268 to 2268, PerformanceTuning.scaledSizes(2160, 2160, 105))
        assertEquals(1836 to 1836, PerformanceTuning.scaledSizes(2160, 2160, 85))
        assertEquals(2372 to 2540, PerformanceTuning.scaledSizes(2064, 2208, 115))
        for (percent in PerformanceTuning.MIN_RESOLUTION..PerformanceTuning.MAX_RESOLUTION step PerformanceTuning.RESOLUTION_STEP) {
            val (width, height) = PerformanceTuning.scaledSizes(2064, 2208, percent)
            assertEquals(0, width % 4)
            assertEquals(0, height % 4)
            assertEquals(true, width <= PerformanceTuning.MAX_SIDE && height <= PerformanceTuning.MAX_SIDE)
        }
    }

    @Test
    fun `the slider stops at the largest step whose sides fit in 4416`() {
        // A Pico 4 Ultra and a Quest 3 both reach 200 %: 4320 and 4416 are within the limit.
        assertEquals(200, PerformanceTuning.maxPercent(2160 to 2160))
        assertEquals(200, PerformanceTuning.maxPercent(2064 to 2208))
        assertEquals(true, PerformanceTuning.scaledSizes(2064, 2208, 200).second <= PerformanceTuning.MAX_SIDE)
        // A larger screen stops earlier: 4416 / 2300 is 192 %, so 190.
        assertEquals(190, PerformanceTuning.maxPercent(2300 to 2300))
        // A small screen stops at the usual largest, an unknown one too.
        assertEquals(PerformanceTuning.MAX_RESOLUTION, PerformanceTuning.maxPercent(1440 to 1600))
        assertEquals(PerformanceTuning.MAX_RESOLUTION, PerformanceTuning.maxPercent(null))
        // A screen already past the limit still offers the smallest step.
        assertEquals(PerformanceTuning.MIN_RESOLUTION, PerformanceTuning.maxPercent(20000 to 20000))
    }

    @Test
    fun `the slider goes to the nearest step and stays within its ends`() {
        val max = 185
        assertEquals(95, PerformanceTuning.sliderChoice(96.4f, max))
        assertEquals(100, PerformanceTuning.sliderChoice(97.6f, max))
        assertEquals(125, PerformanceTuning.sliderChoice(124f, max))
        assertEquals(50, PerformanceTuning.sliderChoice(40f, max))
        assertEquals(185, PerformanceTuning.sliderChoice(199f, max))
    }

    @Test
    fun `any rate between the bounds is a valid choice, a rate that no screen has is not`() {
        assertEquals(120, PerformanceTuning.refreshRate(120))
        assertEquals(60, PerformanceTuning.refreshRate(60))
        assertEquals(0, PerformanceTuning.refreshRate(10))
    }

    @Test
    fun `the rates offered are the round ones the device exposes, up to 144, and the fallback when it exposes none`() {
        assertEquals(listOf(60, 72, 80, 90), PerformanceTuning.offeredRates((60..90).toList(), listOf(72, 90)))
        assertEquals(listOf(72, 80, 90, 100, 120, 144), PerformanceTuning.offeredRates((72..240).toList(), listOf(72, 90)))
        assertEquals(listOf(72, 80, 90, 120), PerformanceTuning.offeredRates(listOf(72, 80, 90, 120), listOf(72, 90)))
        assertEquals(listOf(72, 90), PerformanceTuning.offeredRates(emptyList(), listOf(72, 90)))
    }

    @Test
    fun `the largest image a smaller mode can show is a share of the screen, by steps`() {
        // A Quest 3 at 240 Hz: 3104 x 1664 for both eyes is 1552 x 1664 for one, against 2064 x 2208 at the full mode.
        assertEquals(75, PerformanceTuning.capForMode(1552 to 1664, 2064 to 2208))
        assertEquals(100, PerformanceTuning.capForMode(2064 to 2208, 2064 to 2208))
        assertEquals(PerformanceTuning.MIN_RESOLUTION, PerformanceTuning.capForMode(100 to 100, 2064 to 2208))
        assertEquals(null, PerformanceTuning.capForMode(null, 2064 to 2208))
        assertEquals(null, PerformanceTuning.capForMode(1552 to 1664, null))
    }

    private val screen = 2160 to 2160
    private fun oldRun(image: Int, recommended: Int = 1920) = RunStats(recommended, recommended, image, image, 72, 70, 30, 72, 0, 1000, 800, 5, 60)

    @Test
    fun aChoiceThatDrewSmallerIsPutRightBySizeDrawn() {
        // 130 % asked 2808, the game drew 2400: the choice that draws 2400 is the nearest step, 110 %.
        assertEquals(110, PerformanceTuning.carriedOver(130, screen, oldRun(2400)))
    }

    @Test
    fun aChoiceThatDrewLargerIsPutRightToo() {
        // 110 % asked 2376, a Unity game made it 2970 (137.5 %): 140 % is the nearest step.
        assertEquals(140, PerformanceTuning.carriedOver(110, screen, oldRun(2970)))
    }

    @Test
    fun nothingIsChangedWhenTheGameDrewWhatWasChosen() {
        assertNull(PerformanceTuning.carriedOver(110, screen, oldRun(2376)))
    }

    @Test
    fun nothingIsChangedWithoutAMeasureOrWithTheDefaultOrANewRun() {
        assertNull(PerformanceTuning.carriedOver(110, screen, null))
        assertNull(PerformanceTuning.carriedOver(PerformanceTuning.DEFAULT_RESOLUTION, screen, oldRun(2970)))
        // The image equal to the recommendation is not told apart from a measure that failed.
        assertNull(PerformanceTuning.carriedOver(110, screen, oldRun(1920)))
        // A run counted by a hook that knows the given size is already true.
        assertNull(PerformanceTuning.carriedOver(110, screen, oldRun(2970).copy(givenWidth = 2376, givenHeight = 2376)))
        assertNull(PerformanceTuning.carriedOver(110, null, oldRun(2970)))
    }
}
