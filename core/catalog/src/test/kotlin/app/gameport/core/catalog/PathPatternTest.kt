package app.gameport.core.catalog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PathPatternTest {
    @Test
    fun `a double star takes a whole folder, subfolders included`() {
        assertTrue(PathPattern.matches("hl2/maps/d1_trainstation_01.bsp", "hl2/**"))
        assertTrue(PathPattern.matches("hl2/a.txt", "hl2/**"))
        assertFalse(PathPattern.matches("hl2x/a.txt", "hl2/**"))
        assertFalse(PathPattern.matches("bin/hl2/a.txt", "hl2/**"))
    }

    @Test
    fun `a single star stays inside a folder`() {
        assertTrue(PathPattern.matches("baseq2/pak0.pak", "baseq2/*.pak"))
        assertFalse(PathPattern.matches("baseq2/maps/pak0.pak", "baseq2/*.pak"))
        assertTrue(PathPattern.matches("base/game00.pk4", "base/game0*.pk4"))
        assertFalse(PathPattern.matches("base/game10.pk4", "base/game0*.pk4"))
    }

    @Test
    fun `case does not matter and a Windows separator is a separator`() {
        assertTrue(PathPattern.matches("HL2\\Cfg\\a.cfg", "hl2/**"))
        assertTrue(PathPattern.matches("Base/PAK000.PK4", "base/pak00*.pk4"))
    }

    @Test
    fun `characters that mean something to a regular expression mean nothing here`() {
        assertTrue(PathPattern.matches("a+b(1).txt", "a+b(1).txt"))
        assertFalse(PathPattern.matches("axb(1)atxt", "a+b(1).txt"))
        assertFalse(PathPattern.matches("pak0xpak", "pak0.pak"))
    }

    @Test
    fun `no pattern keeps everything and one match is enough`() {
        assertTrue(PathPattern.anyMatches("anything/at/all", emptyList()))
        assertTrue(PathPattern.anyMatches("platform/a", listOf("hl2/**", "platform/**")))
        assertFalse(PathPattern.anyMatches("bin/a", listOf("hl2/**", "platform/**")))
    }
}
