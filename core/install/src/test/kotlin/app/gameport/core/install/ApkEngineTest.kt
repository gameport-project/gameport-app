package app.gameport.core.install

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkEngineTest {
    @get:Rule val folder = TemporaryFolder()

    private fun zip(name: String, entries: Map<String, ByteArray>): File = folder.newFile(name).also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (path, bytes) ->
                out.putNextEntry(ZipEntry(path))
                out.write(bytes)
                out.closeEntry()
            }
        }
    }

    private fun utf16(vararg strings: String): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(9, 9, 0, 0))
        strings.forEach { write(it.toByteArray(Charsets.UTF_16LE)); write(byteArrayOf(0, 0)) }
    }.toByteArray()

    /** `const-wide vA, #+long` and `const-wide/32 vA, #+int`, as d8 writes the sizes of OBBData. */
    private fun dex(wide: Long, narrow: Int): ByteArray = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
        put(0x18.toByte()); put(1); putLong(wide)
        put(0x17.toByte()); put(2); putInt(narrow)
    }.array()

    @Test
    fun `an Unreal APK gives its engine sheet and the sizes of the files it expects`() {
        val apk = zip("rm2.apk", mapOf(
            "lib/arm64-v8a/libUE4.so" to utf16("Mounted main OBB: %s", "main.%d.%s.obb", "patch.0.%s.obb", "overflow1.%s.obb"),
            "classes.dex" to dex(2_779_543_833L, 1_540_362_083),
        ))
        val facts = ApkEngine.read(listOf(apk))
        assertEquals("unreal", facts.sheet.engine)
        assertEquals("CONSTANT(0)", facts.sheet.of("patch").toString())
        assertEquals("NONE", facts.sheet.of("overflow1").toString())
        assertTrue(facts.sizes!!.containsAll(listOf(2_779_543_833L, 1_540_362_083L)))
        assertNull(facts.unityGuid)
    }

    @Test
    fun `a Unity APK gives its sheet and the GUID its expansion file must carry`() {
        val apk = zip("unity.apk", mapOf(
            "lib/arm64-v8a/libunity.so" to "\u0000%s/main.%d.%s.obb\u0000%s/patch.%d.%s.obb\u0000".toByteArray(Charsets.US_ASCII),
            "assets/unity_obb_guid" to "9a260a61-7803-49d9-af9e-6cee552cee76\n".toByteArray(),
        ))
        val facts = ApkEngine.read(listOf(apk))
        assertEquals("unity", facts.sheet.engine)
        assertEquals("VERSION", facts.sheet.of("main").toString())
        assertNull("sizes are only read for an Unreal game", facts.sizes)
        assertEquals("9a260a61-7803-49d9-af9e-6cee552cee76", facts.unityGuid)
        val obb = zip("main.obb", mapOf("assets/bin/Data/unity_obb_guid" to "9a260a61-7803-49d9-af9e-6cee552cee76".toByteArray()))
        assertEquals("9a260a61-7803-49d9-af9e-6cee552cee76", ApkEngine.unityGuidOfObb(obb))
    }

    @Test
    fun `the engine library may sit in a split APK`() {
        val base = zip("base.apk", mapOf("classes.dex" to dex(3_547_510_538L, 1)))
        val split = zip("split_config.arm64_v8a.apk", mapOf("lib/arm64-v8a/libUnreal.so" to utf16("main.%d.%s.obb", "patch.%d.%s.obb", "overflow%d.%d.%s.obb")))
        val facts = ApkEngine.read(listOf(base, split))
        assertEquals("unreal", facts.sheet.engine)
        assertEquals("VERSION", facts.sheet.of("overflow3").toString())
        assertTrue(3_547_510_538L in facts.sizes!!)
    }

    @Test
    fun `an APK without an engine library or that cannot be read gives an unknown sheet`() {
        val facts = ApkEngine.read(listOf(zip("plain.apk", mapOf("classes.dex" to ByteArray(4)))))
        assertEquals("other", facts.sheet.engine)
        assertEquals("UNKNOWN", facts.sheet.of("main").toString())
        assertEquals("unknown", ApkEngine.read(listOf(File(folder.root, "absent.apk"))).sheet.engine)
        assertNull(ApkEngine.unityGuidOfObb(File(folder.root, "absent.obb")))
    }

    @Test
    fun `what was read survives its written form`() {
        val facts = ApkEngine.Facts(app.gameport.hook.ObbRule.Sheet.fromFormats("unreal", listOf("main.%d.%s.obb")), setOf(5L, 7L), "g")
        val back = ApkEngine.Facts.decode(facts.encode())!!
        assertEquals(facts.sheet.encode(), back.sheet.encode())
        assertEquals(facts.sizes, back.sizes)
        assertEquals("g", back.unityGuid)
        assertNull(ApkEngine.Facts.decode("nonsense"))
    }

    @Test
    fun `the download of the missing files is tried a bounded number of times per build and set of files`() {
        var stored: String? = null
        repeat(ExpansionRepairAttempts.MAX) {
            val (allowed, next) = ExpansionRepairAttempts.next(stored, "build1|main.obb")
            assertTrue(allowed)
            stored = next
        }
        assertEquals(false, ExpansionRepairAttempts.next(stored, "build1|main.obb").first)
        // Another build or another set of missing files is a new matter.
        assertEquals(true, ExpansionRepairAttempts.next(stored, "build2|main.obb").first)
        assertEquals(true, ExpansionRepairAttempts.next("garbage", "build1|main.obb").first)
    }
}
