package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SharpeningTest {
    @Test
    fun `a Quest is asked for its compositor's sharpening whatever the strength, and off asks for nothing`() {
        assertEquals(0, Sharpening.flags(Sharpness.OFF, "meta"))
        for (level in Sharpness.entries - Sharpness.OFF) assertEquals(0x4, Sharpening.flags(level, "meta"))
        assertEquals(listOf(Sharpness.OFF, Sharpness.MEDIUM), Sharpening.offered("meta"))
        assertEquals(Sharpness.MEDIUM, Sharpening.shown(Sharpness.HIGH, "meta"))
    }

    @Test
    fun `a Pico is given the strength of GamePort's own sharpening and nothing is asked of its compositor`() {
        for (level in Sharpness.entries) {
            val flags = Sharpening.flags(level, "pico")
            assertEquals(level.percent, (flags shr Sharpening.OWN_SHIFT) and 0x7F)
            assertEquals(0, flags and 0xF)
        }
        assertEquals(Sharpness.entries, Sharpening.offered("pico"))
    }

    @Test
    fun `a sharpening kept whatever it costs says so, where GamePort does it`() {
        val kept = GameSettings(sharpening = Sharpness.HIGH, sharpeningForced = true)
        assertEquals((100 shl 8) or Sharpening.OWN_FORCED, kept.sharpeningFlags(PlayerDefaults(), "pico"))
        assertEquals(0x4, kept.sharpeningFlags(PlayerDefaults(), "meta"))
        assertEquals(0, GameSettings(sharpening = Sharpness.OFF, sharpeningForced = true).sharpeningFlags(PlayerDefaults(), "pico"))
    }

    @Test
    fun `nothing is offered nor asked on another device`() {
        for (family in listOf("openxr", null)) {
            assertEquals(false, Sharpening.offeredOn(family))
            assertEquals(0, Sharpening.flags(Sharpness.HIGH, family))
        }
    }

    @Test
    fun `a game follows the default unless it has its own choice`() {
        val defaults = PlayerDefaults(sharpening = Sharpness.MEDIUM)
        assertEquals(0x4, GameSettings().sharpeningFlags(defaults, "meta"))
        assertEquals(0, GameSettings(sharpening = Sharpness.OFF).sharpeningFlags(defaults, "meta"))
        assertEquals(100 shl 8, GameSettings(sharpening = Sharpness.HIGH).sharpeningFlags(defaults, "pico"))
        assertEquals(0, GameSettings().sharpeningFlags(PlayerDefaults(), "pico"))
    }
    @Test
    fun `the area goes with GamePort's own sharpening only, and half of the view is left unsaid`() {
        assertEquals((100 shl 8) or (80 shl Sharpening.AREA_SHIFT), GameSettings(sharpening = Sharpness.HIGH, sharpenArea = 80).sharpeningFlags(PlayerDefaults(), "pico"))
        assertEquals(100 shl 8, GameSettings(sharpening = Sharpness.HIGH).sharpeningFlags(PlayerDefaults(), "pico"))
        assertEquals(0x4, GameSettings(sharpening = Sharpness.HIGH, sharpenArea = 80).sharpeningFlags(PlayerDefaults(), "meta"))
        assertEquals(20, Sharpening.area(3))
        assertEquals(65, Sharpening.area(63))
    }

}
