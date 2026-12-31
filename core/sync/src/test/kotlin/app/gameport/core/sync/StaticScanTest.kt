package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StaticScanTest {
    private fun scan(bytes: ByteArray) = StaticScan.Found().also { StaticScan.scan("a.so", bytes.inputStream(), it) }

    @Test fun everyMarkerIsFoundWhereverItStands() {
        for (marker in StaticScan.MARKERS) {
            assertTrue(marker, marker in scan(marker.toByteArray()).byMarker)
            assertTrue(marker, marker in scan("xx $marker yy".toByteArray()).byMarker)
        }
    }

    @Test fun aMarkerCutByTheEndOfAReadIsFound() {
        val bytes = ByteArray((1 shl 20) + 100)
        "SteamAPI_Init".toByteArray().copyInto(bytes, (1 shl 20) - 5)
        assertEquals(setOf("SteamAPI_Init"), scan(bytes).byMarker.keys)
    }

    @Test fun theExpansionFoldersAreRead() {
        assertEquals(setOf("Android/obb/com.example.game"), scan("p=/sdcard/Android/obb/com.example.game/main.obb".toByteArray()).obbPaths)
    }

    @Test fun nothingIsFoundInOtherBytes() {
        val found = scan(ByteArray(4096) { (it % 251).toByte() })
        assertTrue(found.byMarker.isEmpty() && found.obbPaths.isEmpty())
    }
}
