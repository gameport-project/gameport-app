package app.gameport.core.sync

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BinaryIdentityTest {
    /** A minimal 64-bit ELF header with one PT_NOTE program header that holds a GNU build id note. */
    private fun elf(id: ByteArray): ByteArray {
        val b = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN)
        b.put(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1, 1))
        b.putLong(0x20, 64)
        b.putShort(0x36, 56)
        b.putShort(0x38, 1)
        b.putInt(64, 4)
        b.putLong(64 + 8, 200)
        b.putLong(64 + 32, (12 + 4 + id.size).toLong())
        b.putInt(200, 4); b.putInt(204, id.size); b.putInt(208, 3)
        b.position(212); b.put("GNU\u0000".toByteArray(Charsets.ISO_8859_1)); b.put(id)
        return b.array()
    }

    @Test
    fun `the build id is read from the note`() {
        val id = ByteArray(20) { (it + 1).toByte() }
        val print = BinaryIdentity.of(ByteArrayInputStream(elf(id)))
        assertEquals(id.joinToString("") { "%02x".format(it) }, print.buildId)
        assertEquals(512L, print.size)
        assertEquals(64, print.sha256.length)
    }

    @Test
    fun `a file that is not an ELF has no build id, only its hash`() {
        val print = BinaryIdentity.of(ByteArrayInputStream("not a library".toByteArray()))
        assertNull(print.buildId)
        assertEquals(BinaryIdentity.sha256("not a library".toByteArray()), print.sha256)
    }

    @Test
    fun `the static scan finds markers and the expansion folder, and keeps nothing around them`() {
        val bytes = ("xx IsSteamFrame yy Turnip zz /sdcard/Android/obb/com.example.game/main.1.obb ovr_Entitlement_GetIsViewerEntitled").toByteArray()
        val found = StaticScan.Found()
        StaticScan.scan("classes.dex", ByteArrayInputStream(bytes), found)
        assertEquals(setOf("classes.dex"), found.byMarker["IsSteamFrame"])
        assertTrue(found.byMarker.containsKey("Turnip") && found.byMarker.containsKey("ovr_Entitlement"))
        assertEquals(setOf("Android/obb/com.example.game"), found.obbPaths.map { it.substringBefore("/main") }.toSet())
        val text = StaticScan.text(found, 1, emptyList())
        assertTrue(text.length <= 5_000 && !text.contains("sdcard"))
    }

    @Test
    fun `a marker cut by a chunk boundary is still found`() {
        val filler = ByteArray((1 shl 20) - 5) { 'a'.code.toByte() }
        val found = StaticScan.Found()
        StaticScan.scan("lib.so", ByteArrayInputStream(filler + "SteamFrame".toByteArray()), found)
        assertTrue(found.byMarker.containsKey("SteamFrame"))
    }
}
