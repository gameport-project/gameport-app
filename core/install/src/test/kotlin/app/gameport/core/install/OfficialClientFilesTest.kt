package app.gameport.core.install

import app.gameport.hook.CheckedCopy
import app.gameport.hook.OfficialClientBuild
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfficialClientFilesTest {
    @get:Rule val folder = TemporaryFolder()

    private val content = ByteArray(700_000) { (it * 31).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }

    private fun archive(vararg files: Pair<String, ByteArray>): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        out.write(ByteArray(OfficialClientBuild.BEFORE_ZIP) { 7 })
        ZipOutputStream(out).use { zip -> files.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
        return ByteArrayInputStream(out.toByteArray())
    }

    private fun target() = File(folder.root, "made/here/${OfficialClientBuild.LIBRARY}")

    @Test fun `the library is taken out of the archive, read-only`() {
        OfficialClientFiles.unpack(archive("androidarm64/other.so" to ByteArray(9), OfficialClientBuild.ENTRY to content), target(), sha, content.size.toLong())
        assertArrayEquals(content, target().readBytes())
        assertFalse(target().canWrite())
        assertTrue(CheckedCopy.`is`(target(), sha, content.size.toLong()))
        assertEquals(listOf(target().name), target().parentFile!!.list()!!.toList())
    }

    @Test fun `another file, a longer one or none at all leaves nothing`() {
        val changed = content.copyOf().also { it[5] = 0 }
        for (wrong in listOf(archive(OfficialClientBuild.ENTRY to changed), archive(OfficialClientBuild.ENTRY to content + 1), archive(OfficialClientBuild.ENTRY to content.copyOf(10)), archive("x" to content), ByteArrayInputStream(ByteArray(3)))) {
            assertThrows(IOException::class.java) { OfficialClientFiles.unpack(wrong, target(), sha, content.size.toLong()) }
            assertTrue(target().parentFile?.list().orEmpty().isEmpty())
        }
    }

    @Test fun `a file changed since is not taken for the client`() {
        OfficialClientFiles.unpack(archive(OfficialClientBuild.ENTRY to content), target(), sha, content.size.toLong())
        target().setWritable(true)
        target().writeBytes(content.copyOf().also { it[0] = 99 })
        assertFalse(CheckedCopy.`is`(target(), sha, content.size.toLong()))
    }

    @Test fun `the hook and GamePort name the failures of the client the same way`() {
        assertEquals(
            listOf(app.gameport.hook.OfficialClientReason.REFUSED, app.gameport.hook.OfficialClientReason.NO_ANSWER, app.gameport.hook.OfficialClientReason.NOT_STARTED),
            listOf(app.gameport.core.model.OfficialClientProblem.REFUSED, app.gameport.core.model.OfficialClientProblem.NO_ANSWER, app.gameport.core.model.OfficialClientProblem.NOT_STARTED).map { it.code },
        )
        assertEquals("no_file", app.gameport.hook.OfficialClientReason.NO_FILE)
    }

    @Test
    fun `the account a game was prepared for is read from the stand-in's configuration`() {
        assertEquals(7L, OfficialClientFiles.preparedAccount("appid=42\nsteamid=7\nname=Someone\n"))
        assertEquals(0L, OfficialClientFiles.preparedAccount("appid=42\nname=Someone\n"))
        assertEquals(0L, OfficialClientFiles.preparedAccount("steamid=\n"))
    }
}
