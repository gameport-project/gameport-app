package app.gameport.core.catalog

/**
 * The patterns of a manifest that say which files of a game to keep: `*` for any run of characters inside a folder, `**` for any run of
 * characters, folders included, and everything else as it is, without regard to case (the files of a Windows game are).
 */
object PathPattern {
    fun matches(path: String, pattern: String): Boolean = regexOf(pattern).matches(path.replace('\\', '/'))

    /** Whether [path] is kept by at least one of [patterns]. No pattern keeps everything. */
    fun anyMatches(path: String, patterns: List<String>): Boolean = patterns.isEmpty() || patterns.any { matches(path, it) }

    /** [pattern], ready to be tried on many paths. */
    fun regexOf(pattern: String): Regex {
        val out = StringBuilder("^")
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '*' && pattern.getOrNull(i + 1) == '*' -> { out.append(".*"); i++ }
                c == '*' -> out.append("[^/]*")
                else -> out.append(Regex.escape(c.toString()))
            }
            i++
        }
        return Regex(out.append("$").toString(), RegexOption.IGNORE_CASE)
    }
}
