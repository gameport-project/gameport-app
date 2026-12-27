package app.gameport.core.sync

import java.io.InputStream

/**
 * Looks, without running anything, for the words in a game's files that explain why it refuses a device that is not the one it was made for: checks of the store or of the platform, of the
 * Steam Frame, of a graphics driver, and paths to the expansion files written in the game's code. Only which marker is in which file is kept, never any text around it.
 */
object StaticScan {
    val MARKERS = listOf(
        "SteamFrame", "Steam Frame", "IsSteamFrame", "IsLocalSteamFrame", "SteamVR/OpenXR", "Lepton", "Turnip", "SteamAPI_RestartAppIfNecessary", "SteamAPI_Init", "SteamAPI_IsSteamRunning",
        "ovr_Entitlement", "ovr_PlatformInitialize", "ovr_Platform_", "OculusPlatform", "com.oculus.", "PicoPaymentSDK", "Pxr_", "RestartAppIfNecessary",
        "ro.product.model", "Build.MODEL", "ro.build.fingerprint", "IsDeveloperOptionsEnabled", "SafetyNet", "PlayIntegrity",
    )

    /** The files looked into: the code, the native libraries, and Unity's metadata, where the texts a game's scripts compare with are. */
    fun isScanned(name: String): Boolean = name.endsWith(".dex") || (name.startsWith("lib/arm64-v8a/") && name.endsWith(".so")) || name == "assets/bin/Data/Managed/Metadata/global-metadata.dat"

    private const val OBB = "Android/obb/"
    private val packagePath = Regex("""[A-Za-z0-9_.]{3,80}""")
    private const val CHUNK = 1 shl 20
    private const val OVERLAP = 128
    private const val MAX_TEXT = 5_000

    /** Which markers were met, and in which files, and the expansion folders written in the code. */
    class Found {
        val byMarker = linkedMapOf<String, MutableSet<String>>()
        val obbPaths = linkedSetOf<String>()
        val unread = mutableListOf<String>()
    }

    /** Reads [input] (the file [name]) in chunks and notes what it holds into [into]. */
    fun scan(name: String, input: InputStream, into: Found) {
        val buffer = ByteArray(CHUNK + OVERLAP)
        var kept = 0
        while (true) {
            val read = input.read(buffer, kept, CHUNK)
            if (read < 0) break
            val length = kept + read
            val text = String(buffer, 0, length, Charsets.ISO_8859_1)
            for (marker in MARKERS) if (text.contains(marker)) into.byMarker.getOrPut(marker) { linkedSetOf() }.add(name)
            var from = 0
            while (true) {
                val at = text.indexOf(OBB, from)
                if (at < 0) break
                val tail = text.substring(at + OBB.length, minOf(text.length, at + OBB.length + 90))
                packagePath.find(tail)?.takeIf { it.range.first == 0 }?.let { into.obbPaths.add(OBB + it.value) }
                from = at + OBB.length
            }
            kept = minOf(OVERLAP, length)
            System.arraycopy(buffer, length - kept, buffer, 0, kept)
        }
    }

    /** The text for the report, at most 5 KB. */
    fun text(found: Found, scanned: Int, skipped: List<String>): String = buildString {
        appendLine("Markers searched in $scanned file(s) of the game (code and native libraries), without running anything. Only the name of the file that holds each is kept.")
        if (found.byMarker.isEmpty()) appendLine("markers found: none")
        found.byMarker.forEach { (marker, files) -> appendLine("$marker: " + files.take(4).joinToString(", ") + if (files.size > 4) ", and ${files.size - 4} more" else "") }
        if (found.obbPaths.isEmpty()) appendLine("expansion folders written in the code: none") else appendLine("expansion folders written in the code: " + found.obbPaths.take(6).joinToString(", "))
        if (skipped.isNotEmpty()) appendLine("not scanned (too large or past the limit): " + skipped.take(6).joinToString(", ") + if (skipped.size > 6) ", and ${skipped.size - 6} more" else "")
    }.take(MAX_TEXT)
}
