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
    private const val MAX_HITS = 4_096

    // All the words are looked for in one pass over the bytes: one pass for each made the report of a large game take more than a minute.
    private val patterns: List<ByteArray> = (MARKERS + OBB).map { it.toByteArray(Charsets.ISO_8859_1) }
    private val obbIndex = patterns.lastIndex

    /** For each pair of first bytes, one bit for each word that starts with it. */
    private val starts = IntArray(1 shl 16).also { table ->
        check(patterns.size < Int.SIZE_BITS)
        patterns.forEachIndexed { index, word -> table[pair(word[0], word[1])] = table[pair(word[0], word[1])] or (1 shl index) }
    }

    private fun pair(first: Byte, second: Byte): Int = ((first.toInt() and 0xFF) shl 8) or (second.toInt() and 0xFF)

    private fun matches(bytes: ByteArray, at: Int, length: Int, word: ByteArray): Boolean {
        if (at + word.size > length) return false
        for (i in 2 until word.size) if (bytes[at + i] != word[i]) return false
        return true
    }

    /** Which markers were met, and in which files, and the expansion folders written in the code. */
    class Found {
        val byMarker = linkedMapOf<String, MutableSet<String>>()
        val obbPaths = linkedSetOf<String>()
        val unread = mutableListOf<String>()
    }

    private val joined: ByteArray = (MARKERS + OBB).joinToString("") { "$it\n" }.toByteArray(Charsets.ISO_8859_1)

    /** The Kotlin form of [NativeScan.findWords]. */
    private fun findWords(buffer: ByteArray, length: Int, known: Int, every: Int, hits: IntArray): Int {
        var met = known
        var count = 0
        for (at in 0 until length - 1) {
            var candidates = starts[pair(buffer[at], buffer[at + 1])] and (met.inv() or every)
            while (candidates != 0) {
                val index = Integer.numberOfTrailingZeros(candidates)
                candidates = candidates and (candidates - 1)
                if (!matches(buffer, at, length, patterns[index])) continue
                met = met or (1 shl index)
                if (every and (1 shl index) != 0 && count < hits.size - 1) hits[++count] = at
            }
        }
        hits[0] = count
        return met
    }

    /** Reads [input] (the file [name]) in chunks and notes what it holds into [into]. */
    fun scan(name: String, input: InputStream, into: Found) {
        val buffer = ByteArray(CHUNK + OVERLAP)
        var kept = 0
        // One bit for each word already met in this file: it is not compared again.
        var met = 0
        val hits = IntArray(MAX_HITS)
        while (true) {
            val read = input.read(buffer, kept, CHUNK)
            if (read < 0) break
            val length = kept + read
            val every = 1 shl obbIndex
            // A native search that fails is done again in Kotlin on the same bytes.
            val native = if (NativeScan.available) NativeScan.findWords(buffer, length, joined, met, every, hits) else -1
            met = if (native >= 0) native else findWords(buffer, length, met, every, hits)
            for (n in 1..hits[0]) {
                val from = hits[n] + OBB.length
                val tail = String(buffer, from, minOf(length - from, 90), Charsets.ISO_8859_1)
                packagePath.find(tail)?.takeIf { it.range.first == 0 }?.let { into.obbPaths.add(OBB + it.value) }
            }
            MARKERS.forEachIndexed { index, marker -> if (met and (1 shl index) != 0) into.byMarker.getOrPut(marker) { linkedSetOf() }.add(name) }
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
