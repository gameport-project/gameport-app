package app.gameport.core.model

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class SteamFrameBuildTest {
    private val meta = "lib/arm64-v8a/libopenxr_loader_meta.so"
    private val valve = "lib/arm64-v8a/libopenxr_loader_valve.so"
    private val identity = setOf("steam_frame_identity")

    private fun apk(vararg entries: String): String {
        val file = File.createTempFile("game", ".apk").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { zip.putNextEntry(ZipEntry(it)); zip.closeEntry() } }
        return file.path
    }

    @Test
    fun aBuildWithBothLoadersIsToldItIsOnAFrame() {
        assertEquals(identity, SteamFrameBuild.workarounds(listOf(apk(meta, valve)), "meta"))
        assertEquals(identity, SteamFrameBuild.workarounds(listOf(apk(meta), apk(valve)), "meta"))
        for (family in listOf("pico", "openxr")) assertEquals(identity, SteamFrameBuild.workarounds(listOf(apk(meta, valve)), family))
    }

    @Test
    fun anyOtherBuildOrDeviceIsLeftAlone() {
        assertEquals(emptySet<String>(), SteamFrameBuild.workarounds(listOf(apk(meta)), "meta"))
        assertEquals(emptySet<String>(), SteamFrameBuild.workarounds(listOf(apk("lib/arm64-v8a/libopenxr_loader.so")), "meta"))
        assertEquals(emptySet<String>(), SteamFrameBuild.workarounds(listOf(apk(meta, valve)), null))
        assertEquals(emptySet<String>(), SteamFrameBuild.workarounds(listOf("/nowhere.apk"), "meta"))
    }
}
