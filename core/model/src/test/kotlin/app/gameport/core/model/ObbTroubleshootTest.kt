package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the troubleshooting says from the folder. The renamings themselves are the shared rule's (`app.gameport.hook.ObbRule`, tested in the hook with every state the
 * older rules left).
 */
class ObbTroubleshootTest {
    private val pkg = "com.gameport.g2081470"
    private val original = "com.studio.game"

    @Test
    fun `an Unreal game with expansion files and no main file has to be given them again`() {
        assertEquals(ObbTroubleshoot.ReinstallReason.NO_MAIN_FILE, ObbTroubleshoot.reinstallReason(mapOf("vrpreferences.json" to 172L), pkg, original, unreal = true, expectsExpansion = true))
        assertEquals(ObbTroubleshoot.ReinstallReason.NO_MAIN_FILE, ObbTroubleshoot.reinstallReason(emptyMap(), pkg, original, unreal = true, expectsExpansion = true))
    }

    @Test
    fun `an empty expansion file calls for a new copy`() {
        assertEquals(
            ObbTroubleshoot.ReinstallReason.EMPTY_FILE,
            ObbTroubleshoot.reinstallReason(mapOf("main.75.$pkg.obb" to 10L, "patch.0.$pkg.obb" to 0L), pkg, original, unreal = true, expectsExpansion = true),
        )
    }

    @Test
    fun `no reason when the files are there, when the game has none, or when it is not Unreal`() {
        val files = mapOf("main.75.$pkg.obb" to 10L)
        assertNull(ObbTroubleshoot.reinstallReason(files, pkg, original, unreal = true, expectsExpansion = true))
        assertNull(ObbTroubleshoot.reinstallReason(emptyMap(), pkg, original, unreal = true, expectsExpansion = false))
        assertNull(ObbTroubleshoot.reinstallReason(emptyMap(), pkg, original, unreal = false, expectsExpansion = true))
    }

    @Test
    fun `the outcome puts the reinstallation first, then what was fixed`() {
        assertEquals(TroubleshootOutcome.NOTHING_FOUND, Troubleshooting().outcome)
        assertEquals(TroubleshootOutcome.NOTHING_FOUND, Troubleshooting(advice = listOf(TroubleshootAdvice.PATCH_OUTDATED)).outcome)
        val fixed = listOf(ObbTroubleshoot.Rename("a", "b"))
        assertEquals(TroubleshootOutcome.FIXED, Troubleshooting(fixed = fixed).outcome)
        assertEquals(TroubleshootOutcome.NEEDS_REINSTALL, Troubleshooting(fixed = fixed, reinstall = ObbTroubleshoot.ReinstallReason.NO_MAIN_FILE).outcome)
    }
}
