package app.gameport.core.sync

import java.io.InputStream

/** Finds the Steam interface versions a game's library asks for (SteamClient022, SteamUser023, ...), and what the shim answers to them, read from their bytes. */
object SteamInterfaces {
    private const val NAME = """Steam[A-Za-z]{3,40}"""
    private const val MACRO = """STEAM[A-Z_]{2,40}_INTERFACE(?:_V(?:ERSION)?)?"""
    private val asked = Regex("""$NAME\d{3}|${MACRO}_?\d{3}""")

    // A name of the shim counts only as a whole text: the names of its C++ classes hold versions it may not hand out.
    private val whole = Regex("""(?<![^\n])(?:$NAME|$MACRO)(?:_?\d{3})?(?![^\n])""")
    private val number = Regex("""_?\d{3}$""")
    private const val BLOCK = 64 * 1024
    private const val OVERLAP = 80

    /** What the shim does with a version a game asks for. */
    enum class Answer {
        /** It names this version. */
        SAME,

        /** It knows the interface in other versions only, and answers with one of them. */
        OTHER_VERSION,

        /** It recognises the interface by the start of its name and names no version: its binary does not say which one its functions are of. */
        ANY_VERSION,

        /** It does not know the interface. */
        NONE,
    }

    /** The names written in the shim: whole versions, and starts of names that it compares with what is asked. */
    class Offer internal constructor(private val names: Set<String>) {
        private val versioned = names.filterTo(mutableSetOf()) { number.containsMatchIn(it) }.mapTo(mutableSetOf(), ::family)
        private val families = names.mapTo(mutableSetOf(), ::family)

        fun answerTo(version: String): Answer = when {
            version in names -> Answer.SAME
            family(version) in versioned -> Answer.OTHER_VERSION
            family(version) in families -> Answer.ANY_VERSION
            else -> Answer.NONE
        }
    }

    /** The interface of a name, without its version: "SteamUser", "STEAMVIDEO". */
    private fun family(name: String): String = name.replace(number, "").substringBefore("_INTERFACE")

    fun find(bytes: ByteArray): List<String> = find(bytes.inputStream())

    fun find(input: InputStream): List<String> = scan(input, asked).toList()

    fun offered(input: InputStream): Offer = Offer(scan(input, whole))

    /** Reads the stream block by block, so a large library never sits in memory. */
    private fun scan(input: InputStream, names: Regex): Set<String> {
        val found = sortedSetOf<String>()
        val buffer = ByteArray(BLOCK + OVERLAP)
        var carried = 0
        var first = true
        while (true) {
            val read = input.read(buffer, carried, BLOCK)
            val length = carried + maxOf(read, 0)
            val text = String(CharArray(length) { index ->
                val b = buffer[index].toInt() and 0xFF
                if (b in 32..126) b.toChar() else '\n'
            })
            // A name at the edge of what is read may be cut there: it is found whole with the block before or after.
            names.findAll(text).forEach { if ((first || it.range.first > 0) && (read < 0 || it.range.last < length - 1)) found += it.value }
            if (read < 0) return found
            carried = minOf(OVERLAP, length)
            first = first && carried == length
            System.arraycopy(buffer, length - carried, buffer, 0, carried)
        }
    }
}
