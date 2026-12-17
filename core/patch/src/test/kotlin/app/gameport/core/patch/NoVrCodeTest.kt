package app.gameport.core.patch

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoVrCodeTest {
    @get:Rule val folder = TemporaryFolder()

    private fun apk(vararg parts: Pair<String, ByteArray>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip -> parts.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
    }

    private fun elf(machine: Int) = ByteArray(64).also {
        it[0] = 0x7F; it[1] = 'E'.code.toByte(); it[2] = 'L'.code.toByte(); it[3] = 'F'.code.toByte(); it[4] = 2
        it[18] = (machine and 0xFF).toByte(); it[19] = (machine shr 8).toByte()
    }

    private fun text(value: String) = value.toByteArray()

    @Test fun aWebGameWithoutNativeCodeCannotRunInVr() {
        val file = apk("classes.dex" to text("dex"), "assets/www/index.html" to text("<html></html>"), "assets/www/scripts/c3runtime.js" to text("var viewport={vr:1}"))
        assertTrue(NoVrCode.cannotRunInVr(listOf(file)))
    }

    @Test fun whatGamePortAddsIsNotTheGamesOwnCode() {
        val file = apk("classes.dex" to text("dex"), "lib/arm64-v8a/libsteamclient.so" to elf(machine = 0xB7), "lib/arm64-v8a/libXrApiLayer_gameport.so" to elf(machine = 0xB7))
        assertTrue(NoVrCode.cannotRunInVr(listOf(file)))
    }

    @Test fun anyLibraryOfTheGameMakesItPossiblyVr() {
        assertFalse(NoVrCode.cannotRunInVr(listOf(apk("lib/arm64-v8a/libunity.so" to text("x")))))
        assertFalse(NoVrCode.cannotRunInVr(listOf(apk("lib/arm64-v8a/libopenxr_loader.so" to text("x")))))
    }

    @Test fun aLibraryHiddenInTheAssetsStillCounts() {
        assertFalse(NoVrCode.cannotRunInVr(listOf(apk("assets/engine.bin" to elf(machine = 0xB7)))))
        assertFalse(NoVrCode.cannotRunInVr(listOf(apk("assets/payload/libgame.so" to text("x")))))
    }

    @Test fun aLibraryForAPcIsNotCodeThatRunsHere() {
        assertTrue(NoVrCode.cannotRunInVr(listOf(apk("assets/www/greenworks-linux64.node" to elf(machine = 0x3E), "classes.dex" to text("dex")))))
    }

    @Test fun theManifestOfGamePortsOwnLayerIsNotTheGames() {
        assertTrue(NoVrCode.cannotRunInVr(listOf(apk("assets/openxr/1/api_layers/implicit.d/XrApiLayer_gameport.json" to text("{\"library_path\":\"libXrApiLayer_gameport.so\", \"openxr\":1}")))))
    }

    @Test fun aPageThatAsksForAnImmersiveSessionIsVr() {
        assertFalse(NoVrCode.cannotRunInVr(listOf(apk("assets/www/app.js" to text("navigator.xr.requestSession('immersive-vr')")))))
        assertFalse(NoVrCode.cannotRunInVr(listOf(apk("assets/www/app.js" to text("x".repeat(70_000) + "WebXR")))))
    }

    @Test fun oneSplitWithCodeMakesItVr() {
        val base = apk("classes.dex" to text("dex"))
        val split = apk("lib/arm64-v8a/libgame.so" to text("x"))
        assertFalse(NoVrCode.cannotRunInVr(listOf(base, split)))
    }

    @Test fun nothingToReadOrAnUnreadableFileIsNotProof() {
        assertFalse(NoVrCode.cannotRunInVr(emptyList()))
        assertFalse(NoVrCode.cannotRunInVr(listOf(folder.newFile().also { it.writeText("not a zip") })))
        assertFalse(NoVrCode.cannotRunInVr(listOf(File(folder.root, "missing.apk"))))
    }

    @Test fun whatCannotBeReadIsUnknownNotNo() {
        org.junit.Assert.assertNull(NoVrCode.verdict(emptyList()))
        org.junit.Assert.assertNull(NoVrCode.verdict(listOf(File(folder.root, "missing.apk"))))
        org.junit.Assert.assertEquals(false, NoVrCode.verdict(listOf(apk("lib/arm64-v8a/libunity.so" to text("x")))))
        org.junit.Assert.assertEquals(true, NoVrCode.verdict(listOf(apk("classes.dex" to text("dex")))))
    }
}
