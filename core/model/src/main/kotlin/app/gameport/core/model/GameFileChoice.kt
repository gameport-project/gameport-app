package app.gameport.core.model

/** A file inside the game's package that can be sent: its path, its size, and the size the package keeps it in. */
data class GameFile(val path: String, val size: Long, val stored: Long) {
    val name: String get() = path.substringAfterLast('/')
}

/**
 * Which files of an installed game a player can choose to send with a report, when the developer has to read the game itself to find a problem: its code (native libraries, Java code), its
 * manifest and the few settings files of its engine. It is a list of what is allowed, so nothing else can ever be offered: never what GamePort wrote in the game (one of its files names the
 * Steam account), never a save, never the game's content.
 */
object GameFileChoice {
    /** What the chosen files may take in the zip, about: a little under what the relay takes. */
    const val MAX_ZIPPED_BYTES = 290_000_000L

    /** What a file kept uncompressed in the package takes once in the zip: native code comes out at half its size or less. */
    private const val ZIPPED_SHARE = 0.55

    /** The most files the relay takes in one sending. */
    const val MAX_FILES = 300

    private val JAVA_CODE = Regex("""classes\d*\.dex""")
    private val SETTINGS = setOf(
        "AndroidManifest.xml",
        "assets/bin/Data/Managed/Metadata/global-metadata.dat",
        "assets/bin/Data/boot.config",
        "assets/UECommandLine.txt",
        "assets/UE4CommandLine.txt",
    )

    /** The names the relay takes. The letters are written out: on Android a word character is a letter of any language, and the relay takes only these. */
    private val NAME = Regex("""[A-Za-z0-9_][A-Za-z0-9_ .+\-/]{0,199}""")

    /** The files of [entries] (the whole package) that can be offered: the [wanted] ones first, then by name. */
    fun offered(entries: List<GameFile>, wanted: Set<String> = emptySet()): List<GameFile> {
        val libraries = LibraryChoice.ofDeviceAbi(entries.map { LibraryChoice.Library(it.path, it.size, it.stored) }).map { it.path }.toSet()
        return entries
            .filter { (it.path in libraries || JAVA_CODE.matches(it.path) || it.path in SETTINGS) && NAME.matches(it.path) && ".." !in it.path }
            .distinctBy { it.path }
            .sortedWith(compareBy<GameFile>({ it.name !in wanted }, { it.name.lowercase() }, { it.path }))
            .take(MAX_FILES)
    }

    /** The paths ticked beforehand: the files the developer asked for, by their names. */
    fun ticked(offered: List<GameFile>, wanted: Set<String>): Set<String> = offered.filter { it.name in wanted }.map { it.path }.toSet()

    /** Whether the chosen files are too large to go together. */
    fun tooLarge(chosen: List<GameFile>): Boolean = chosen.sumOf { if (it.stored < it.size) it.stored else (it.size * ZIPPED_SHARE).toLong() } > MAX_ZIPPED_BYTES
}
