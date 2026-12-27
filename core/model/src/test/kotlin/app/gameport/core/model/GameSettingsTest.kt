package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameSettingsTest {
    private val defaults = PlayerDefaults(heightCm = 175)

    @Test
    fun `the disguise of the Pico store and the access to all the files are off until the player turns them on`() {
        val settings = GameSettings()
        assertEquals(WorkaroundMode.AUTO, settings.picoDisguise)
        assertFalse(settings.allFilesAccess)
        val chosen = settings.copy(picoDisguise = WorkaroundMode.ON, allFilesAccess = true)
        assertTrue(chosen.picoDisguise == WorkaroundMode.ON && chosen.allFilesAccess)
        // One does not carry the other.
        assertFalse(settings.copy(picoDisguise = WorkaroundMode.ON).allFilesAccess)
        assertEquals(WorkaroundMode.AUTO, settings.copy(allFilesAccess = true).picoDisguise)
    }

    @Test
    fun `a game without its own height follows the defaults`() {
        val settings = GameSettings(seated = true)
        assertTrue(settings.followsDefaults)
        assertEquals(175, settings.effectiveHeightCm(defaults))
        assertEquals(163, settings.eyeHeightCm(defaults))
    }

    @Test
    fun `a game's own height is not changed by the defaults`() {
        val own = GameSettings(seated = true, heightCm = 160)
        assertFalse(own.followsDefaults)
        assertEquals(160, own.effectiveHeightCm(defaults))
        assertEquals(160, own.effectiveHeightCm(PlayerDefaults(heightCm = 190)))
    }

    @Test
    fun `using the global configuration is dropping the game's own height`() {
        val own = GameSettings(seated = true, heightCm = 160)
        val reset = own.copy(heightCm = null)
        assertEquals(175, reset.effectiveHeightCm(defaults))
        assertTrue(reset.seated)
    }

    @Test
    fun `seated mode is off until the player asks for it`() {
        assertFalse(GameSettings().seated)
    }

    @Test
    fun `following the recentering of the headset is left to GamePort until the player chooses`() {
        assertEquals(RecenterMode.AUTO, GameSettings().recenter)
    }

    @Test
    fun `a game is fetched from the normal channel until the player picks another`() {
        assertEquals(UpdateChannels.NORMAL, GameSettings().channelName)
        assertEquals("beta", GameSettings(channel = "beta").channelName)
    }

    @Test
    fun `the controllers vibrate as the game asks until the player picks another strength`() {
        assertEquals(100, GameSettings().hapticsPercent)
        assertEquals(HapticsStrength.NORMAL, HapticsStrength.CHOICES.first())
    }

    @Test
    fun `a stored strength that is not one of the choices means no choice was made`() {
        HapticsStrength.CHOICES.forEach { assertEquals(it, HapticsStrength.normalize(it)) }
        assertEquals(HapticsStrength.NORMAL, HapticsStrength.normalize(75))
        assertEquals(HapticsStrength.NORMAL, HapticsStrength.normalize(-1))
        assertEquals(HapticsStrength.NORMAL, HapticsStrength.normalize(1000))
    }

    @Test
    fun `the tilt of the hands is none until the player chooses, and anything unreadable is none`() {
        assertEquals(HandTilt.NONE, GameSettings().handTilt)
        assertTrue(GameSettings().handTilt.isNone)
        assertEquals("0,0,0", HandTilt.NONE.layerText)
        assertEquals(HandTilt(-20, 15, 3), HandTilt.parse("-20,15,3"))
        assertEquals("-20,15,3", HandTilt(-20, 15, 3).layerText)
        for (bad in listOf(null, "", "1,2", "1,2,3,4", "a,b,c", "1.5,2,3", "91,0,0", "0,-91,0")) assertEquals(HandTilt.NONE, HandTilt.parse(bad))
        // A value past the limits is held to them when written for the layer.
        assertEquals("90,-90,0", HandTilt(500, -500, 0).layerText)
    }
}
