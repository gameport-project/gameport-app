package app.gameport.core.model.vr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VrPlatformsTest {
    private fun device(manufacturer: String, brand: String = manufacturer, vararg features: String) =
        DeviceInfo(manufacturer, brand, "model", features.toSet())

    @Test
    fun `a quest is reported as meta even when it also has head tracking`() {
        val quest = device("Oculus", features = arrayOf("android.hardware.vr.headtracking"))
        assertEquals(MetaQuestPlatform, VrPlatforms.detect(quest))
    }

    @Test
    fun `a pico is recognised by its manufacturer`() {
        assertEquals(PicoPlatform, VrPlatforms.detect(device("PICO")))
    }

    @Test
    fun `an unknown headset with head tracking falls back to openxr`() {
        val other = device("SomeVendor", features = arrayOf("android.hardware.vr.headtracking"))
        assertEquals(OpenXrPlatform, VrPlatforms.detect(other))
    }

    @Test
    fun `a phone is not a headset`() {
        assertNull(VrPlatforms.detect(device("Google", features = arrayOf("android.hardware.camera"))))
    }

    @Test
    fun `patched games get every platform's launcher category once`() {
        val categories = VrPlatforms.allImmersiveLauncherCategories
        assertEquals(categories.distinct(), categories)
        assertEquals(
            setOf("com.oculus.intent.category.VR", "com.yvr.intent.category.VR", "org.khronos.openxr.intent.category.IMMERSIVE_HMD"),
            categories.toSet(),
        )
    }

    @Test
    fun `only the family whose store refuses a re-signed game is said to`() {
        assertTrue(VrPlatforms.refusesReSignedGames(PicoPlatform.id))
        assertFalse(VrPlatforms.refusesReSignedGames(MetaQuestPlatform.id))
        assertFalse(VrPlatforms.refusesReSignedGames(OpenXrPlatform.id))
        assertFalse(VrPlatforms.refusesReSignedGames(null))
        // A game that did not start is worth offering a name of GamePort's own on a Quest too, though nothing renames a game there by itself.
        assertTrue(VrPlatforms.renameMayHelp(PicoPlatform.id))
        assertTrue(VrPlatforms.renameMayHelp(MetaQuestPlatform.id))
        assertFalse(VrPlatforms.renameMayHelp(OpenXrPlatform.id))
        assertFalse(VrPlatforms.renameMayHelp(null))
    }

    @Test
    fun `the disguise is for a Pico, and for a Quest from Horizon OS 2_10`() {
        assertTrue(PicoPlatform.storeDisguise(null))
        listOf("2.10.0", "2.10", "2.11.1", "3.0").forEach { assertTrue(it, MetaQuestPlatform.storeDisguise(it)) }
        listOf("2.9.0", "2.1", "1.99", "", "abc", null).forEach { assertFalse(it.toString(), MetaQuestPlatform.storeDisguise(it)) }
        assertFalse(OpenXrPlatform.storeDisguise("9.9"))
    }

    @Test
    fun `only a pico draws the small notification icon as it is`() {
        assertTrue(PicoPlatform.drawsSmallNotificationIconAsGiven)
        assertFalse(MetaQuestPlatform.drawsSmallNotificationIconAsGiven)
        assertFalse(OpenXrPlatform.drawsSmallNotificationIconAsGiven)
    }

    @Test
    fun `a pico neither groups notifications nor posts an alert again`() {
        assertFalse(PicoPlatform.groupsNotifications)
        assertFalse(PicoPlatform.repostsAlerts)
        assertTrue(MetaQuestPlatform.groupsNotifications)
        assertTrue(MetaQuestPlatform.repostsAlerts)
        assertTrue(OpenXrPlatform.groupsNotifications)
        assertTrue(OpenXrPlatform.repostsAlerts)
    }
}
