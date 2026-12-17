package app.gameport.core.patch.zip

import app.gameport.core.patch.PatchSession

import java.io.File
import java.util.Random
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** [FastZipRewriter] must produce what [ZipRewriter] produces: same entries, same order, same bytes, and stored data on its boundary. */
class FastZipRewriterTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun source(): File {
        val file = temp.newFile("in.zip")
        val random = Random(3)
        ZipOutputStream(file.outputStream()).use { zip ->
            fun stored(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name).apply {
                    method = ZipEntry.STORED; size = bytes.size.toLong(); compressedSize = size
                    crc = CRC32().apply { update(bytes) }.value
                })
                zip.write(bytes); zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("folder/")); zip.closeEntry()
            zip.putNextEntry(ZipEntry("a.txt")); zip.write("hello ".repeat(9000).toByteArray()); zip.closeEntry()
            stored("lib/arm64-v8a/libgame.so", ByteArray(70_001).also(random::nextBytes))
            stored("assets/data.bin", ByteArray(3 * 1024 * 1024 + 7).also(random::nextBytes))
            stored("assets/empty", ByteArray(0))
            stored("assets/accentué.txt", "é".toByteArray())
            zip.putNextEntry(ZipEntry("META-INF/CERT.RSA")); zip.write(1); zip.closeEntry()
        }
        return file
    }

    private fun describe(file: File): List<String> = ZipFile.builder().setFile(file).get().use { zip ->
        zip.entries.toList().map { entry ->
            val raw = zip.getRawInputStream(entry).readBytes()
            val content = zip.getInputStream(entry).readBytes()
            // Not the offset itself: ZipRewriter reserves room for zip64 sizes in front of a compressed entry it writes. What Android needs is the boundary.
            val boundary = if (entry.name.endsWith(".so")) 16 * 1024 else 4
            val aligned = entry.method != ZipEntry.STORED || entry.dataOffset % boundary == 0L
            "${entry.name} method=${entry.method} size=${entry.size} crc=${entry.crc} aligned=$aligned raw=${raw.contentHashCode()} content=${content.contentHashCode()}"
        }
    }

    @Test
    fun `copied, dropped, replaced, added and streamed entries come out as from ZipRewriter`() {
        val input = source()
        val big = temp.newFile("big.bin").apply { writeBytes(ByteArray(1_500_003) { (it % 7).toByte() }) }
        val streamed = mapOf("assets/streamed.bin" to PatchSession.StreamedFile(big, big.length(), CRC32().apply { update(big.readBytes()) }.value))
        val replaced = mapOf("a.txt" to "changed ".repeat(500).toByteArray())
        val stored = mapOf("lib/arm64-v8a/libadded.so" to ByteArray(5000) { 9 }, "assets/gameport/steam.cfg" to "x=1".toByteArray())
        val drop = { name: String -> name.startsWith("META-INF/") }

        val usual = temp.newFile("usual.zip")
        ZipRewriter.rewrite(input, usual, replaced, stored, drop, streamed)
        val fast = temp.newFile("fast.zip")
        FastZipRewriter.rewrite(input, fast, replaced, stored, drop, streamed)

        assertEquals(describe(usual), describe(fast))
        assertTrue(describe(fast).none { "aligned=false" in it })
    }

    @Test
    fun `an output that already held a longer file is replaced whole`() {
        val input = source()
        val fresh = temp.newFile("fresh.zip")
        FastZipRewriter.rewrite(input, fresh, emptyMap(), emptyMap(), { false })
        val reused = temp.newFile("reused.zip").apply { writeBytes(ByteArray(9_000_000) { 5 }) }
        FastZipRewriter.rewrite(input, reused, emptyMap(), emptyMap(), { false })

        assertEquals(fresh.length(), reused.length())
        assertEquals(describe(fresh), describe(reused))
    }

    /** A zip of one stored entry, written by hand: the odd names tested here are ones no ordinary writer produces. */
    private fun zipWithName(name: ByteArray, extra: ByteArray = ByteArray(0)): File {
        val data = "x".toByteArray()
        val crc = CRC32().apply { update(data) }.value.toInt()
        val b = java.nio.ByteBuffer.allocate(512).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.putInt(0x04034b50).putShort(20).putShort(0).putShort(0).putInt(0x210000).putInt(crc).putInt(1).putInt(1)
        b.putShort(name.size.toShort()).putShort(extra.size.toShort()).put(name).put(extra).put(data)
        val start = b.position()
        b.putInt(0x02014b50).putShort(20).putShort(20).putShort(0).putShort(0).putInt(0x210000).putInt(crc).putInt(1).putInt(1)
        b.putShort(name.size.toShort()).putShort(extra.size.toShort()).putShort(0).putShort(0).putShort(0).putInt(0).putInt(0).put(name).put(extra)
        val length = b.position() - start
        b.putInt(0x06054b50).putShort(0).putShort(0).putShort(1).putShort(1).putInt(length).putInt(start).putShort(0)
        return temp.newFile().apply { writeBytes(b.array().copyOf(b.position())) }
    }

    private fun assertLeftToZipRewriter(input: File) {
        val failure = assertThrows(IllegalStateException::class.java) { FastZipRewriter.rewrite(input, temp.newFile(), emptyMap(), emptyMap(), { false }) }
        assertTrue(failure.message, "not stored as it reads" in failure.message.orEmpty())
    }

    @Test
    fun `a name given by a unicode path field is left to ZipRewriter`() {
        val raw = "AndroidManifest.xml".toByteArray()
        val other = "other.xml".toByteArray()
        val extra = java.nio.ByteBuffer.allocate(9 + other.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putShort(0x7075).putShort((5 + other.size).toShort()).put(1).putInt(CRC32().apply { update(raw) }.value.toInt()).put(other).array()
        assertLeftToZipRewriter(zipWithName(raw, extra))
    }

    @Test
    fun `a Windows name with backslashes is left to ZipRewriter`() {
        assertLeftToZipRewriter(zipWithName("lib\\arm64-v8a\\libgame.so".toByteArray()))
    }

    @Test
    fun `a name that is not UTF-8 is left to ZipRewriter`() {
        assertLeftToZipRewriter(zipWithName("assets/caf".toByteArray() + 0x82.toByte() + ".txt".toByteArray()))
    }

    @Test
    fun `a streamed file that is not what was announced is refused`() {
        val file = temp.newFile("s.bin").apply { writeBytes(ByteArray(1000) { 3 }) }
        val crc = CRC32().apply { update(file.readBytes()) }.value
        for (wrong in listOf(PatchSession.StreamedFile(file, 900, crc), PatchSession.StreamedFile(file, 1000, crc + 1))) {
            assertThrows(IllegalStateException::class.java) { FastZipRewriter.rewrite(source(), temp.newFile(), emptyMap(), emptyMap(), { false }, mapOf("assets/s.bin" to wrong)) }
            File(temp.root, "in.zip").delete()
        }
    }

    @Test
    fun `something that is not a zip is refused`() {
        val junk = temp.newFile("junk").apply { writeBytes(ByteArray(4000) { 1 }) }
        assertThrows(Exception::class.java) { FastZipRewriter.rewrite(junk, temp.newFile(), emptyMap(), emptyMap(), { false }) }
    }
}
