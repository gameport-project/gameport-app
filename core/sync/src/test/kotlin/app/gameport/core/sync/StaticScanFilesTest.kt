package app.gameport.core.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StaticScanFilesTest {
    @Test
    fun `the code, the native libraries and Unity's metadata are looked into, nothing else`() {
        assertTrue(StaticScan.isScanned("classes2.dex"))
        assertTrue(StaticScan.isScanned("lib/arm64-v8a/libil2cpp.so"))
        assertTrue(StaticScan.isScanned("assets/bin/Data/Managed/Metadata/global-metadata.dat"))
        assertFalse(StaticScan.isScanned("lib/x86_64/libil2cpp.so"))
        assertFalse(StaticScan.isScanned("assets/bin/Data/data.unity3d"))
    }

    @Test
    fun `the name of the Steam Frame's runtime is found in the metadata`() {
        val found = StaticScan.Found()
        StaticScan.scan("global-metadata.dat", "xxSteamVR/OpenXRyy".byteInputStream(), found)
        assertTrue("global-metadata.dat" in found.byMarker.getValue("SteamVR/OpenXR"))
    }
}
