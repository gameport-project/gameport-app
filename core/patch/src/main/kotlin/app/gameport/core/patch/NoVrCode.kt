package app.gameport.core.patch

import java.io.File
import java.util.zip.ZipFile

/**
 * Tells, from the files of a game alone, that it cannot run in VR: a game that draws in VR needs native code (the OpenXR loader and the engine are libraries), so a version
 * without a single native library, and with nothing that asks a browser for an immersive session, is a flat game whatever its store page says (a web game in a browser view, for one).
 *
 * The answer is a "yes" only when everything is certain: a file that cannot be read, or anything that looks like VR, makes it "no", which keeps the game as it was.
 */
object NoVrCode {
    /**
     * What GamePort puts in a game itself: not the game's own code, so a game that carries nothing else still has none. A library a patch adds one day has to be listed here, or
     * the first look at the patched game would find code in it.
     */
    private val GAMEPORT_OWN = setOf("libsteamclient.so", "libgameport_keys.so", "libXrApiLayer_gameport.so")

    /** What a page says when it asks for a VR or AR session (the WebXR API) or names OpenXR. */
    private val XR_WORDS = listOf("navigator.xr", "immersive-vr", "immersive-ar", "webxr", "openxr", "requestsession", "xrsession")

    /** The manifest of GamePort's own OpenXR layer: it names OpenXR, and is not the game's. */
    private const val GAMEPORT_LAYER_MANIFEST = "assets/openxr/1/api_layers/implicit.d/XrApiLayer_gameport.json"

    private val TEXT_EXTENSIONS = setOf("js", "mjs", "html", "htm", "json", "txt", "xml", "ts")

    /**
     * True when none of [files] (the APK and its parts) holds native code of the game, nor a web page that asks for VR; false when something does; null when it could not be told
     * (nothing to read, a file that cannot be read, such as an APK being replaced): what was known before then stays.
     */
    fun verdict(files: List<File>): Boolean? = if (files.isEmpty()) null else runCatching { files.all { onlyOrdinaryCode(it) } }.getOrNull()

    /** True only when it is certain (see [verdict]). */
    fun cannotRunInVr(files: List<File>): Boolean = verdict(files) == true

    private fun onlyOrdinaryCode(file: File): Boolean = ZipFile(file).use { zip ->
        val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
        if (entries.any { it.name.endsWith(".so", ignoreCase = true) && it.name.substringAfterLast('/') !in GAMEPORT_OWN }) return@use false
        // A native library hidden under another name would still be a library: a file that is one for this kind of device (64-bit ARM) counts too. The same file for a PC (the Windows or Linux part of a web game) cannot be loaded here.
        if (entries.any { it.size >= 20 && it.name.substringAfterLast('/') !in GAMEPORT_OWN && isArm64Library(zip, it) }) return@use false
        entries.filter { it.name.startsWith("assets/") && it.name != GAMEPORT_LAYER_MANIFEST && it.name.substringAfterLast('.', "").lowercase() in TEXT_EXTENSIONS }
            .none { entry -> zip.getInputStream(entry).use { mentionsXr(it) } }
    }

    private fun isArm64Library(zip: ZipFile, entry: java.util.zip.ZipEntry): Boolean = zip.getInputStream(entry).use { input ->
        val head = ByteArray(20)
        var have = 0
        while (have < head.size) { val n = input.read(head, have, head.size - have); if (n < 0) break; have += n }
        have == head.size && head[0] == 0x7F.toByte() && head[1] == 'E'.code.toByte() && head[2] == 'L'.code.toByte() && head[3] == 'F'.code.toByte() &&
            head[4] == 2.toByte() && head[18] == 0xB7.toByte() && head[19] == 0.toByte()
    }

    /** Reads a text a piece at a time, so a long script is never held whole. */
    private fun mentionsXr(input: java.io.InputStream): Boolean {
        val longest = XR_WORDS.maxOf { it.length }
        val buffer = ByteArray(64 * 1024)
        var carry = ""
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return false
            val text = (carry + String(buffer, 0, read, Charsets.ISO_8859_1)).lowercase()
            if (XR_WORDS.any { it in text }) return true
            carry = text.takeLast(longest - 1)
        }
    }
}
