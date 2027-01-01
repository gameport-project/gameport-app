package app.gameport.core.sync

/**
 * The two loops over every byte of a game's files, in `libgameport_reportscan.so` (Rust, sources in `core/sync/native/reportscan`): in Kotlin they made a report take more than a
 * minute. [StaticScan] and [XrStrings] keep a Kotlin form of each, used where the library cannot be: no library for this processor, or one whose answer on known bytes is wrong.
 */
internal object NativeScan {
    /** Set by the test that compares both forms on a computer. */
    @Volatile var forced: Boolean? = null

    private val loaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("gameport_reportscan")
            selfTest()
        }.getOrDefault(false)
    }

    val available: Boolean get() = forced ?: loaded

    /** See `find_words` in the sources: [words] is the words each ended by a line break, [hits] takes the number of positions of the words of [every], then the positions. */
    @JvmStatic external fun findWords(buffer: ByteArray, length: Int, words: ByteArray, met: Int, every: Int, hits: IntArray): Int

    /** Four bytes (little endian) telling how many bytes were dealt with, then the runs of text that may name a controller, one a line. */
    @JvmStatic external fun textRuns(buffer: ByteArray, length: Int, last: Boolean): ByteArray?

    fun selfTest(): Boolean {
        val hits = IntArray(4)
        val bytes = "ab cd\u0000/user/hand".toByteArray(Charsets.ISO_8859_1)
        val met = findWords(bytes, bytes.size, "cd\nzz\nab\n".toByteArray(), 0, 4, hits)
        val runs = textRuns(bytes, bytes.size, true) ?: return false
        return met == 5 && hits[0] == 1 && hits[1] == 0 && runs.copyOfRange(4, runs.size).toString(Charsets.ISO_8859_1) == "/user/hand\n" && runs[0].toInt() == bytes.size
    }
}
