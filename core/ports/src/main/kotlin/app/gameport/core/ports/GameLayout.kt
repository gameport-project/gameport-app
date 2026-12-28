package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.DataSpec
import app.gameport.core.catalog.PathPattern
import java.io.File

/**
 * Where a game is in what Steam gives of it. The paths of a manifest start at the folder of the game, and Steam's can have a folder around it: Entropy : Zero is
 * started as `Entropy Zero/hl2.exe -game EntropyZero`, so what the port calls `EntropyZero` can be `Entropy Zero/EntropyZero` there. Looked for rather than written in the
 * manifest: it works either way, and still does when the makers of a game change it.
 */
object GameLayout {
    private const val DEPTH = 2

    /** The files that tell where the game is: its key files, and what the port verifies when the port has one game. */
    fun proofs(data: DataSpec?, source: DataSource): List<String> {
        val alone = source.rename.isEmpty() && data?.sources.orEmpty().count { it.type == "steam" } == 1
        return (source.keyFiles + if (alone) data?.verify.orEmpty().map { it.path } else emptyList()).distinct()
    }

    /**
     * The folder the game is in, by the [paths] of its files: empty when it is not in another one, else with a slash at its end. The one where the most of what the source
     * keeps is, then the most of [proofs], then the least deep. Null when nothing the source keeps is anywhere: there is nothing in it for the port.
     */
    fun of(paths: Collection<String>, source: DataSource, proofs: List<String> = source.keyFiles): String? {
        if (paths.isEmpty()) return null
        if (source.include.isEmpty() && proofs.isEmpty()) return ""
        val patterns = source.include.ifEmpty { listOf("**") }.map(PathPattern::regexOf)
        val known = proofs.map { it.lowercase() }.toSet()
        class Seen(val patterns: MutableSet<Int> = HashSet(), val proofs: MutableSet<String> = HashSet())
        val seen = HashMap<String, Seen>()
        for (path in paths) {
            var start = 0
            for (level in 0..DEPTH) {
                val inside = path.substring(start)
                val matched = patterns.indices.filter { patterns[it].matches(inside) }
                if (matched.isNotEmpty()) {
                    val place = seen.getOrPut(path.substring(0, start)) { Seen() }
                    place.patterns += matched
                    inside.lowercase().takeIf { it in known }?.let { place.proofs += it }
                }
                start = path.indexOf('/', start) + 1
                if (start == 0) break
            }
        }
        return seen.entries.minWithOrNull(compareBy({ -it.value.patterns.size }, { -it.value.proofs.size }, { it.key.count { c -> c == '/' } }, { it.key }))?.key
    }

    /** [path] from the folder of the game, or null when it is not in it. */
    fun inGame(path: String, folder: String): String? = if (path.startsWith(folder, ignoreCase = true)) path.substring(folder.length) else null

    /** The folder of the game in [download], where it was downloaded to: [download] itself when nothing tells. */
    fun rootIn(download: File, source: DataSource, proofs: List<String> = source.keyFiles): File =
        of(FilePlacement.pathsOf(download), source, proofs)?.takeIf { it.isNotEmpty() }?.let { File(download, it.trimEnd('/')) } ?: download
}
