package app.gameport.core.patch.signing

import app.gameport.core.patch.ApkPatchEngine
import app.gameport.core.patch.BinarySource
import app.gameport.core.patch.PatchAssets
import app.gameport.core.patch.PatchContext
import app.gameport.core.patch.SigningKeyStore
import app.gameport.core.patch.zip.ZipRewriter

import com.android.apksig.ApkVerifier
import com.reandroid.apk.ApkModule
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import java.io.File
import java.util.Random
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkSigningTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val keys by lazy { SigningKeyStore(temp.newFolder().resolve("key.p12")) }

    /** A real, unsigned APK: a binary manifest, a stored native library bigger than the 1 MiB pieces the digest is cut in, and a compressed file. */
    private fun unsignedApk(libraryBytes: Int = 5 * 1024 * 1024 + 123): File {
        val base = temp.newFile("base.apk")
        val module = ApkModule()
        module.setManifest(AndroidManifestBlock.empty().apply {
            setPackageName("app.gameport.test")
            setVersionCode(1)
            setMinSdkVersion(26)
        })
        module.writeApk(base)
        val library = ByteArray(libraryBytes).also { Random(7).nextBytes(it) }
        val out = temp.newFile("unsigned.apk")
        ZipFile(base).use { source ->
            ZipOutputStream(out.outputStream()).use { zip ->
                for (entry in source.entries()) {
                    zip.putNextEntry(ZipEntry(entry.name))
                    source.getInputStream(entry).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("lib/arm64-v8a/libgame.so").apply {
                    method = ZipEntry.STORED; size = library.size.toLong(); compressedSize = library.size.toLong()
                    crc = CRC32().apply { update(library) }.value
                })
                zip.write(library); zip.closeEntry()
                zip.putNextEntry(ZipEntry("assets/readme.txt")); zip.write("hello ".repeat(5000).toByteArray()); zip.closeEntry()
            }
        }
        return out
    }

    private fun rewritten(source: File): File {
        val out = temp.newFile()
        ZipRewriter.rewrite(source, out, replaced = emptyMap(), stored = mapOf("assets/gameport/steam.cfg" to "x=1".toByteArray()), dropIf = { false })
        return out
    }

    @Test
    fun `an apk signed in place verifies with v2 and v3 and no v1`() {
        val apk = rewritten(unsignedApk())
        KotlinApkSigner.sign(apk, keys, 26)

        val result = ApkVerifier.Builder(apk).build().verify()
        assertTrue(result.errors.joinToString(), result.isVerified)
        assertTrue(result.isVerifiedUsingV2Scheme)
        assertTrue(result.isVerifiedUsingV3Scheme)
        assertFalse(result.isVerifiedUsingV1Scheme)
    }

    @Test
    fun `no entry moves or changes when the file is signed`() {
        val apk = rewritten(unsignedApk())
        val before = ZipFile(apk).use { zip -> zip.entries().asSequence().associate { it.name to zip.getInputStream(it).readBytes() } }
        val beforeOffsets = dataOffsets(apk)
        KotlinApkSigner.sign(apk, keys, 26)
        val after = ZipFile(apk).use { zip -> zip.entries().asSequence().associate { it.name to zip.getInputStream(it).readBytes() } }

        assertEquals(before.keys, after.keys)
        before.forEach { (name, bytes) -> assertArrayEquals(name, bytes, after.getValue(name)) }
        // The libraries stay on the page boundary Android maps them from.
        assertEquals(beforeOffsets, dataOffsets(apk))
        assertTrue(beforeOffsets.getValue("lib/arm64-v8a/libgame.so") % (16 * 1024) == 0L)
    }

    @Test
    fun `signed in place and signed as a copy give the same certificate`() {
        val apk = rewritten(unsignedApk())
        val copy = temp.newFile("copy.apk")
        com.android.apksig.ApkSigner.Builder(listOf(keys.signerConfig())).setInputApk(apk).setOutputApk(copy)
            .setMinSdkVersion(26).setV1SigningEnabled(false).setAlignmentPreserved(true).build().sign()
        KotlinApkSigner.sign(apk, keys, 26)

        val inPlace = ApkVerifier.Builder(apk).build().verify().signerCertificates.single()
        val asCopy = ApkVerifier.Builder(copy).build().verify().signerCertificates.single()
        assertEquals(asCopy, inPlace)
    }

    @Test
    fun `a file signed once is refused and left as it was`() {
        val apk = rewritten(unsignedApk())
        KotlinApkSigner.sign(apk, keys, 26)
        val signed = apk.readBytes()
        try {
            KotlinApkSigner.sign(apk, keys, 26)
            fail("signed twice")
        } catch (_: IllegalStateException) {
        }
        assertArrayEquals(signed, apk.readBytes())
    }

    @Test
    fun `something that is not an apk is refused and left as it was`() {
        val junk = temp.newFile("junk.apk").apply { writeBytes(ByteArray(5000) { 3 }) }
        try {
            KotlinApkSigner.sign(junk, keys, 26)
            fail("signed junk")
        } catch (_: Exception) {
        }
        assertArrayEquals(ByteArray(5000) { 3 }, junk.readBytes())
    }

    @Test
    fun `the engine writes the same apk as before for a small game`() {
        val source = unsignedApk(libraryBytes = 20_000)
        val output = temp.newFile("patched.apk")
        ApkPatchEngine(keys).patch(
            input = source,
            output = output,
            patches = emptyList(),
            context = PatchContext(steamAppId = 1, steamId = 2, personaName = "test", gameName = "Game"),
            assets = PatchAssets(BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }),
        )
        val result = ApkVerifier.Builder(output).build().verify()
        assertTrue(result.errors.joinToString(), result.isVerified)
        assertFalse(File(output.parentFile, output.name + ".unsigned").exists())
    }

    @Test
    fun `when signing in place fails the game is still signed, as a copy`() {
        val source = unsignedApk(libraryBytes = 20_000)
        val output = temp.newFile("patched.apk")
        val file = temp.newFolder().resolve("key.p12")
        val failing = object : SigningKeyStore(file) {
            override fun engineConfig(): com.android.apksig.DefaultApkSignerEngine.SignerConfig = error("no engine today")
        }
        patchPlain(failing, source, output)

        val result = ApkVerifier.Builder(output).build().verify()
        assertTrue(result.errors.joinToString(), result.isVerified)
        assertFalse(File(output.parentFile, output.name + ".unsigned").exists())
    }

    @Test
    fun `signing a copy, the way back, still works`() {
        val output = temp.newFile("patched.apk")
        val unsigned = File(temp.root, "patched.apk.unsigned")
        val source = unsignedApk(libraryBytes = 20_000)
        ApkSigning(keys, inPlace = emptyList()).writeSigned(output, unsigned, write = { source.copyTo(it, overwrite = true) }, onWritten = {})
        val result = ApkVerifier.Builder(output).build().verify()
        assertTrue(result.errors.joinToString(), result.isVerified)
    }

    private fun verifyBothSchemes(apk: File) {
        // Each scheme on the Android versions that read it.
        val v2 = ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(26).setMaxCheckedPlatformVersion(27).build().verify()
        assertTrue(v2.allErrors.joinToString(), v2.isVerified && v2.isVerifiedUsingV2Scheme)
        val v3 = ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(29).build().verify()
        assertTrue(v3.allErrors.joinToString(), v3.isVerified && v3.isVerifiedUsingV3Scheme)
    }

    /** The digest computed here in Kotlin, standing in for the native library, which only exists for Android. */
    private val kotlinDigester = ContentDigester { apk, entries, padding, directory, end ->
        NativeContentDigest.contentDigestOf(listOf(apk.readBytes().copyOf(entries.toInt()) + ByteArray(padding), directory, end))
    }

    @Test
    fun `an apk signed with an external digest verifies with v2 and v3`() {
        for (size in listOf(20_000, (1 shl 20) - 700, 5 * 1024 * 1024 + 123)) {
            val apk = rewritten(unsignedApk(libraryBytes = size))
            val offsets = dataOffsets(apk)
            RustApkSigner.sign(apk, keys, kotlinDigester)
            verifyBothSchemes(apk)
            assertEquals(offsets, dataOffsets(apk))
            listOf("base.apk", "unsigned.apk").forEach { File(temp.root, it).delete() }
        }
    }

    @Test
    fun `the external digest signer signs with the same certificate as apksig`() {
        val apk = rewritten(unsignedApk())
        val other = temp.newFile().also { apk.copyTo(it, overwrite = true) }
        KotlinApkSigner.sign(other, keys, 26)
        RustApkSigner.sign(apk, keys, kotlinDigester)
        assertEquals(
            ApkVerifier.Builder(other).build().verify().signerCertificates.single(),
            ApkVerifier.Builder(apk).build().verify().signerCertificates.single(),
        )
    }

    @Test
    fun `a digest that fails leaves the file untouched`() {
        val apk = rewritten(unsignedApk(libraryBytes = 20_000))
        val before = apk.readBytes()
        try {
            RustApkSigner.sign(apk, keys) { _, _, _, _, _ -> throw java.io.IOException("disk") }
            fail("signed without a digest")
        } catch (_: java.io.IOException) {
        }
        assertArrayEquals(before, apk.readBytes())
    }

    @Test
    fun `a signed file is refused by the external digest signer and left as it was`() {
        val apk = rewritten(unsignedApk(libraryBytes = 20_000))
        RustApkSigner.sign(apk, keys, kotlinDigester)
        val signed = apk.readBytes()
        try {
            RustApkSigner.sign(apk, keys, kotlinDigester)
            fail("signed twice")
        } catch (_: IllegalStateException) {
        }
        assertArrayEquals(signed, apk.readBytes())
    }

    @Test
    fun `the engine uses the native digester when there is one`() {
        var asked = 0
        val output = temp.newFile("patched.apk")
        patchPlain(keys, unsignedApk(libraryBytes = 20_000), output) { _ ->
            ContentDigester { apk, entries, padding, directory, end -> asked++; kotlinDigester.digest(apk, entries, padding, directory, end) }
        }
        assertEquals(1, asked)
        verifyBothSchemes(output)
    }

    @Test
    fun `when the native digester fails the game is signed in place by apksig`() {
        val output = temp.newFile("patched.apk")
        patchPlain(keys, unsignedApk(libraryBytes = 20_000), output) { _ -> ContentDigester { _, _, _, _, _ -> error("native broke") } }
        verifyBothSchemes(output)
    }

    @Test
    fun `when both ways in place fail the game is signed as a copy`() {
        val output = temp.newFile("patched.apk")
        val failing = object : SigningKeyStore(temp.newFolder().resolve("key.p12")) {
            override fun engineConfig(): com.android.apksig.DefaultApkSignerEngine.SignerConfig = error("no engine today")
        }
        patchPlain(failing, unsignedApk(libraryBytes = 20_000), output) { _ -> ContentDigester { _, _, _, _, _ -> error("native broke") } }
        verifyBothSchemes(output)
        assertFalse(File(output.parentFile, output.name + ".unsigned").exists())
    }

    @Test
    fun `the steps told to the screen are the same whichever way the game is signed`() {
        val working = { _: File -> kotlinDigester }
        val broken = { _: File -> ContentDigester { _, _, _, _, _ -> error("native broke") } }
        val failingKeys = object : SigningKeyStore(temp.newFolder().resolve("key.p12")) {
            override fun engineConfig(): com.android.apksig.DefaultApkSignerEngine.SignerConfig = error("no engine today")
        }
        val source = unsignedApk(libraryBytes = 20_000)
        fun steps(store: SigningKeyStore, native: (File) -> ContentDigester?): List<String> {
            val told = mutableListOf<String>()
            ApkPatchEngine(store, native).patch(
                input = source,
                output = temp.newFile(),
                patches = emptyList(),
                context = PatchContext(steamAppId = 1, steamId = 2, personaName = "test", gameName = "Game"),
                assets = PatchAssets(BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }),
                onStep = { told += it },
            )
            return told
        }

        val expected = listOf("write", "sign")
        assertEquals("native", expected, steps(keys, working))
        assertEquals("native fails", expected, steps(keys, broken))
        assertEquals("no native", expected, steps(keys) { null })
        assertEquals("both in place fail", expected, steps(failingKeys, broken))
    }

    @Test
    fun `a patch that fails leaves no half written game behind`() {
        val output = temp.newFile("patched.apk")
        try {
            ApkPatchEngine(keys) { null }.patch(
                input = unsignedApk(libraryBytes = 20_000),
                output = output,
                patches = emptyList(),
                context = PatchContext(steamAppId = 1, steamId = 2, personaName = "test", gameName = "Game"),
                assets = PatchAssets(BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }),
                onStep = { if (it == "sign") throw java.io.IOException("no space left") },
            )
            fail("the failure was swallowed")
        } catch (e: java.io.IOException) {
            assertEquals("no space left", e.message)
        }
        assertFalse(output.exists())
    }

    private fun patchPlain(store: SigningKeyStore, source: File, output: File, native: (File) -> ContentDigester? = { null }) = ApkPatchEngine(store, native).patch(
        input = source,
        output = output,
        patches = emptyList(),
        context = PatchContext(steamAppId = 1, steamId = 2, personaName = "test", gameName = "Game"),
        assets = PatchAssets(BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }, BinarySource { ByteArray(8).inputStream() }),
    )

    /** Where each entry's data starts, read from the local headers. */
    private fun dataOffsets(apk: File): Map<String, Long> =
        org.apache.commons.compress.archivers.zip.ZipFile.builder().setFile(apk).get().use { zip ->
            zip.entries.asSequence().associate { it.name to it.dataOffset }
        }
}
