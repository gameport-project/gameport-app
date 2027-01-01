package app.gameport.feature.ports

import app.gameport.core.catalog.needsNothing
import app.gameport.core.catalog.ApkSource
import app.gameport.core.catalog.ApkSpec
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.DataSpec
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.SourcePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortGroupsTest {
    private fun port(category: String = "source-port", vararg sources: DataSource) = PortManifest(
        schemaVersion = 1, id = "port", name = "Port", category = category, formFactors = listOf("vr"),
        apk = ApkSpec(ApkSource("github", "owner/repo"), "*.apk"), data = if (sources.isEmpty()) null else DataSpec(sources.toList()),
    )

    private fun source(platform: String, required: Boolean = true) = DataSource("id", "user-file", platform, required = required)

    @Test
    fun everyComputerIsOneConsole() {
        assertEquals(PortTab.PC, consoleOf(port(sources = arrayOf(source(SourcePlatform.PC_STEAM)))))
        assertEquals(PortTab.PC, consoleOf(port(sources = arrayOf(source(SourcePlatform.PC_OTHER)))))
        assertEquals(SourcePlatform.N64, consoleOf(port(sources = arrayOf(source(SourcePlatform.N64), source(SourcePlatform.PC_OTHER)))))
    }

    @Test
    fun anEmulatorAndAPortThatReadsNothingHaveNoConsole() {
        assertNull(consoleOf(port(category = "emulator", sources = arrayOf(source(SourcePlatform.PS2)))))
        assertNull(consoleOf(port()))
    }

    @Test
    fun nothingToProvideWithoutARequiredSource() {
        assertTrue(port().needsNothing)
        assertTrue(port(sources = arrayOf(source(SourcePlatform.PC_STEAM, required = false))).needsNothing)
        assertFalse(port(sources = arrayOf(source(SourcePlatform.PC_STEAM))).needsNothing)
    }

    @Test
    fun theShoulderButtonsMoveOneTabAndStopAtBothEnds() {
        val tabs = listOf("a", "b", "c")
        assertEquals("b", steppedTab(tabs, "a", 1))
        assertEquals("a", steppedTab(tabs, "a", -1))
        assertEquals("c", steppedTab(tabs, "c", 1))
    }
}
