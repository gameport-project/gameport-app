package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.PathPattern
import java.io.File

/**
 * The files of a game the player brings, from a copy of their own (another launcher, a disc, a computer): finding the game in the folder they
 * point at, and telling whether it is all there, before anything is moved.
 */
object ManualFiles {
    sealed interface Check {
        /** Every file Steam lists for the game is there, in its size. */
        data object Complete : Check

        /** The key files the manifest names are there, and there is no list to compare with: taken, as not compared. */
        data object Unverified : Check

        data class Missing(val files: List<String>) : Check
    }

    /**
     * The folder, [root] or one under it (down to [depth] levels), that holds the game as the manifest lays it out: the one where the most files
     * the source keeps are, as the player may point at the game, at a folder around it, or at one of its own folders (`hl2`).
     */
    fun locate(root: File, source: DataSource, depth: Int = 3): File? {
        if (!root.isDirectory) return null
        val candidates = mutableListOf<File>()
        fun collect(dir: File, level: Int) {
            candidates += dir
            if (level >= depth) return
            dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.sortedBy { it.name }?.forEach { collect(it, level + 1) }
        }
        collect(root, 0)
        // Pointed at one of the game's own folders (`hl2`): the folder around it is the game.
        val first = source.include.map { it.substringBefore('/') }.toSet()
        root.parentFile?.takeIf { root.name in first && it.isDirectory }?.let { candidates += it }
        val scored = candidates.filter { FilePlacement.isPresent(it, source.include) }.map { it to matching(it, source).size }.filter { it.second > 0 }
        return scored.maxByOrNull { it.second }?.first
    }

    /** The files of [game] that the source keeps, as paths in the layout of the game. */
    fun matching(game: File, source: DataSource): List<String> = game.walkTopDown().filter { it.isFile }
        .map { it.relativeTo(game).path.replace(File.separatorChar, '/') }
        .filter { PathPattern.anyMatches(it, source.include) }.toList()

    /**
     * Whether the copy at [game] is complete: the key files of the source, and, when there is a list, every file Steam lists (a size other than
     * Steam's is another edition of the game, not a missing file). A copy with neither is taken as it is.
     */
    fun check(game: File, source: DataSource, expected: Map<String, Set<Long>>?): Check {
        val missing = mutableListOf<String>()
        source.keyFiles.filterNot { File(game, it).isFile }.forEach { missing += it }
        if (expected != null) {
            for ((path, sizes) in expected) {
                if (sizes.none { it > 0L } || !PathPattern.anyMatches(path, source.include)) continue
                val file = File(game, path)
                // A file missing or empty is missing; another size is another edition of the game, which is not refused.
                if (!file.isFile || file.length() == 0L) missing += path
            }
        }
        return when {
            missing.isNotEmpty() -> Check.Missing(missing.distinct().take(MAX_LISTED))
            expected != null -> Check.Complete
            else -> Check.Unverified
        }
    }

    private const val MAX_LISTED = 20
}
