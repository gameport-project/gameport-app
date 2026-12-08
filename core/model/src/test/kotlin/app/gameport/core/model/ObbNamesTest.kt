package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObbNamesTest {
    private val pkg = "com.vankrupt.pavlov"

    @Test
    fun `a data file at the top of the depot goes to the top of the folder`() {
        assertEquals("main_assets_all.bundle", ObbNames.placement("main_assets_all.bundle", pkg))
    }

    @Test
    fun `the way to the folder is not repeated`() {
        assertEquals("main_assets_all.bundle", ObbNames.placement("obb/main_assets_all.bundle", pkg))
        assertEquals("main_assets_all.bundle", ObbNames.placement("Android/obb/main_assets_all.bundle", pkg))
        assertEquals("main_assets_all.bundle", ObbNames.placement("Android/obb/$pkg/main_assets_all.bundle", pkg))
        assertEquals("sub/data.bin", ObbNames.placement("obb/$pkg/sub/data.bin", pkg))
    }

    @Test
    fun `folders below are kept`() {
        assertEquals("aa/Android/x.bundle", ObbNames.placement("aa/Android/x.bundle", pkg))
    }

    @Test
    fun `an expansion file always goes at the top`() {
        assertEquals("main.416.$pkg.obb", ObbNames.placement("somewhere/deep/main.416.$pkg.obb", pkg))
    }

    @Test
    fun `an APK and what the downloader keeps are not placed`() {
        assertNull(ObbNames.placement("app.apk", pkg))
        assertNull(ObbNames.placement("sub/other.APK", pkg))
        assertNull(ObbNames.placement(".DepotDownloader/staging/file", pkg))
        assertNull(ObbNames.placement("", pkg))
        assertNull(ObbNames.placement("obb", pkg))
    }

    @Test
    fun `a file is in an obb folder when the depot puts it there`() {
        assertEquals(true, ObbNames.inObbFolder("obb/assets/a.bundle", pkg))
        assertEquals(true, ObbNames.inObbFolder("Android/obb/$pkg/a.bundle", pkg))
        assertEquals(true, ObbNames.inObbFolder("x/$pkg/a.bundle", pkg))
        assertEquals(false, ObbNames.inObbFolder("res/layout.xml", pkg))
        assertEquals(false, ObbNames.inObbFolder("main_assets_all.bundle", pkg))
        assertEquals(false, ObbNames.inObbFolder("obb", pkg))
    }

    @Test
    fun `the small data files some games put beside the game are not expansion files named after a version`() {
        // What Cubism ships: two tiny files, no .obb.
        assertFalse(ObbNames.hasVersioned(listOf("vrpreferences.json", "RuntimeActionBindings.json"), "com.tvb.cubism"))
        assertFalse(ObbNames.hasVersioned(emptyList(), "com.tvb.cubism"))
    }

    @Test
    fun `a main or patch expansion file named after a version code is one`() {
        assertTrue(ObbNames.hasVersioned(listOf("main.944116.com.vertigogames.ImpactDevelopment.obb", "chunk.1.com.vertigogames.ImpactDevelopment.obb"), "com.vertigogames.ImpactDevelopment"))
        assertTrue(ObbNames.hasVersioned(listOf("patch.12.com.example.game.obb"), "com.example.game"))
        assertFalse(ObbNames.hasVersioned(listOf("main.12.com.other.game.obb"), "com.example.game"))
    }

    @Test
    fun `a depot that spells the folder out with the old package name lands in the game's own folder`() {
        val came = "com.cmgames.unloop"
        assertEquals("main_assets_all.bundle", ObbNames.placement("Android/obb/$came/main_assets_all.bundle", pkg, came))
        assertEquals("sub/data.bin", ObbNames.placement("obb/$came/sub/data.bin", pkg, came))
        assertTrue(ObbNames.inObbFolder("Android/obb/$came/a.bundle", pkg, came))
        assertEquals(
            listOf("Android/obb/$came/main.1.$came.obb" to "main.1.$came.obb"),
            ObbNames.selectPlaced(listOf("Android/obb/$came/main.1.$came.obb"), pkg, came),
        )
        // Without the other name, the old package is not the game's: what a depot publishes under it is not its folder.
        assertEquals("$came/main_assets_all.bundle", ObbNames.placement("Android/obb/$came/main_assets_all.bundle", pkg))
    }

}
