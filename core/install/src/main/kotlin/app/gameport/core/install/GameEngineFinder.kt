package app.gameport.core.install

import app.gameport.core.model.GameEngine
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Tells what engine a game is made with, and its version, from its installed APK files (the base and its splits) and the entries of its manifest. Each engine is told by a file or an entry
 * only it has. A version is taken where the engine itself writes it, and left out when it is not there or not certain: other versions are written in the same files.
 */
object GameEngineFinder {
    /** Raised when the rules change, so that what was kept is read again. */
    const val REVISION = 1

    /** [complete] is false when a file could not be read, or when Unity's library was left out: what is said then may be missing something, and is not to be kept. */
    data class Found(val engine: GameEngine?, val complete: Boolean)

    private val ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    private val UNREAL_LIBRARIES = listOf("libUnreal.so", "libUE4.so", "libUE5.so")
    private val UNREAL_ENTRIES = listOf("com.epicgames.unreal.GameActivity", "com.epicgames.ue4.GameActivity")
    private const val UNITY_LIBRARY = "libunity.so"
    private const val GODOT_LIBRARY = "libgodot_android.so"

    private const val UNITY_DATA = "assets/bin/Data/globalgamemanagers"
    private const val UNITY_BUNDLE = "assets/bin/Data/data.unity3d"

    /** The files Cordova and Capacitor put in every application they make. */
    private val WEB_FILES = listOf("assets/www/cordova.js", "assets/capacitor.config.json")

    /** How much of the start of a data file is looked at: the version is in its first 80 bytes. */
    private const val HEAD_BYTES = 600

    /** The most that is read of one of Unity's libraries (17 to 25 MB in the games seen), and how long all of them can take. */
    private const val MAX_LIBRARY_BYTES = 64L * 1024 * 1024
    private const val MAX_LIBRARY_MS = 5_000L

    private const val UNITY = "\\d{4}\\.\\d{1,2}\\.\\d{1,3}[abfp]\\d{1,3}"
    private val UNITY_VERSION = Regex("(?<![\\d.])$UNITY(?![\\d.])")

    /** In its library, Unity writes its own version with the 12 letters and digits of its build. Every other version there (of a branch, of an old format) goes without them. */
    private val UNITY_BUILD = Regex("(?<![\\d.])($UNITY)(?:c\\d{1,3})?(?: \\([0-9a-f]{12}\\)|_[0-9a-f]{12}(?![0-9A-Za-z]))")
    private const val LONGEST_BUILD = 48

    private val UNREAL_VERSION = Regex("\\d{1,2}(?:\\.\\d{1,3}){1,3}")
    private val UNREAL_BRANCH = Regex("-(\\d{1,2}\\.\\d{1,3})$")

    /**
     * [metaData] gives the text of an entry of the game's manifest, or null when it has none. [search] is whether Unity's library can be searched when the data of the game do not give the
     * version: everything else reads a few hundred bytes, this reads the whole library. [clock] is in milliseconds, and stands still while the device sleeps.
     */
    fun find(apks: List<File>, metaData: (String) -> String?, search: Boolean = true, clock: () -> Long = { System.nanoTime() / 1_000_000 }): Found {
        unrealOf(metaData)?.let { return Found(it, complete = true) }
        val zips = apks.map { apk -> runCatching { ZipFile(apk) }.getOrNull() }
        try {
            val readable = zips.filterNotNull()
            val allRead = apks.isNotEmpty() && readable.size == zips.size
            fun holds(name: String) = readable.any { it.getEntry(name) != null }
            fun holdsLibrary(name: String) = ABIS.any { holds("lib/$it/$name") }
            return when {
                UNREAL_LIBRARIES.any(::holdsLibrary) -> Found(GameEngine(GameEngine.UNREAL), allRead)
                holdsLibrary(UNITY_LIBRARY) || holds(UNITY_DATA) || holds(UNITY_BUNDLE) -> unityOf(readable, allRead, search, clock)
                holdsLibrary(GODOT_LIBRARY) -> Found(GameEngine(GameEngine.GODOT), allRead)
                // The page of a wrapped game, only once every file has shown that no engine is there.
                allRead && WEB_FILES.any(::holds) -> Found(GameEngine(GameEngine.WEB), complete = true)
                else -> Found(null, allRead)
            }
        } finally {
            zips.forEach { zip -> runCatching { zip?.close() } }
        }
    }

    /** Unreal writes its version in the manifest of every game (`5.8.4`), and its branch (`++UE5+Release-5.8`), which says a part of it. */
    private fun unrealOf(metaData: (String) -> String?): GameEngine? {
        val versions = UNREAL_ENTRIES.mapNotNull { metaData("$it.EngineVersion") }
        val branches = UNREAL_ENTRIES.mapNotNull { metaData("$it.EngineBranch") }
        if (versions.isEmpty() && branches.isEmpty()) return null
        val version = versions.map { it.trim() }.firstOrNull { UNREAL_VERSION.matches(it) } ?: branches.firstNotNullOfOrNull { UNREAL_BRANCH.find(it.trim())?.groupValues?.get(1) }
        return GameEngine(GameEngine.UNREAL, version)
    }

    private fun unityOf(zips: List<ZipFile>, allRead: Boolean, search: Boolean, clock: () -> Long): Found {
        var complete = allRead
        fun <T> read(name: String, take: (InputStream) -> T?): T? = zips.firstNotNullOfOrNull { zip ->
            zip.getEntry(name)?.let { entry -> runCatching { zip.getInputStream(entry).use(take) }.onFailure { complete = false }.getOrNull() }
        }
        val quick = read(UNITY_DATA) { unityVersionOfData(head(it)) } ?: read(UNITY_BUNDLE) { unityVersionOfBundle(head(it)) }
        if (quick != null) return Found(GameEngine(GameEngine.UNITY, quick), complete = true)
        if (!search) return Found(GameEngine(GameEngine.UNITY), complete = false)
        // One limit for all the libraries. Reaching it is an answer that is kept, "Unity, version not found": the same reading would be as long the next time.
        val until = clock() + MAX_LIBRARY_MS
        val version = ABIS.firstNotNullOfOrNull { abi -> read("lib/$abi/$UNITY_LIBRARY") { stream -> unityVersionOfLibrary(stream) { clock() < until } } }
        return Found(GameEngine(GameEngine.UNITY, version), complete || version != null)
    }

    private fun head(stream: InputStream): ByteArray {
        val head = ByteArray(HEAD_BYTES)
        return head.copyOf(fill(stream, head, 0))
    }

    /** The version at the start of `globalgamemanagers`. A game can be built without it (`0.0.0`): null then. */
    internal fun unityVersionOfData(head: ByteArray): String? = UNITY_VERSION.find(String(head, 0, minOf(head.size, HEAD_BYTES), Charsets.ISO_8859_1))?.value

    /** The version in the header of `data.unity3d`: "UnityFS", the number of the format, the oldest player that reads it, then the version of Unity that wrote it, each text ended by a zero. */
    internal fun unityVersionOfBundle(head: ByteArray): String? {
        val text = String(head, 0, minOf(head.size, HEAD_BYTES), Charsets.ISO_8859_1)
        if (!text.startsWith("UnityFS\u0000")) return null
        val player = "UnityFS\u0000".length + 4
        val written = text.indexOf('\u0000', player).takeIf { it >= 0 } ?: return null
        val end = text.indexOf('\u0000', written + 1).takeIf { it >= 0 } ?: return null
        return UNITY_VERSION.matchAt(text.substring(written + 1, end), 0)?.value
    }

    /** Unity's own version in its library, or null when it is not there, when two are, or when there was no time to tell: [goOn] is asked between two pieces and stops the reading. */
    internal fun unityVersionOfLibrary(stream: InputStream, goOn: () -> Boolean): String? {
        val found = HashSet<String>()
        val buffer = ByteArray(256 * 1024)
        var kept = 0
        var total = 0L
        while (total < MAX_LIBRARY_BYTES) {
            if (!goOn()) return null
            val size = fill(stream, buffer, kept)
            val last = size < buffer.size
            total += size - kept
            // A version is told by the point after its four digits, and looked at once the whole of it is in the buffer.
            for (point in 4 until if (last) size else size - LONGEST_BUILD) {
                if (buffer[point] != '.'.code.toByte() || (1..4).any { buffer[point - it] !in DIGITS }) continue
                val from = maxOf(0, point - 5)
                UNITY_BUILD.find(String(buffer, from, minOf(size, point + LONGEST_BUILD) - from, Charsets.ISO_8859_1))?.takeIf { it.range.first <= point - from }?.let { found += it.groupValues[1] }
            }
            if (last) break
            kept = LONGEST_BUILD + 5
            buffer.copyInto(buffer, 0, size - kept, size)
        }
        return found.singleOrNull()
    }

    private val DIGITS = '0'.code.toByte()..'9'.code.toByte()

    /** Fills [buffer] from [from] on, and says how much of it is filled: less than the whole only at the end of the file. */
    private fun fill(stream: InputStream, buffer: ByteArray, from: Int): Int {
        var size = from
        while (size < buffer.size) {
            val read = stream.read(buffer, size, buffer.size - size)
            if (read < 0) break
            size += read
        }
        return size
    }
}
