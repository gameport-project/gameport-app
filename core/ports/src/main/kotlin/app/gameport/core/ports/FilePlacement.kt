package app.gameport.core.ports

import app.gameport.core.catalog.ManifestValidator
import app.gameport.core.catalog.PathPattern
import java.io.File

/**
 * Puts the files a port needs where it reads them: from the folder a game was downloaded to, only those the manifest keeps, under the same
 * relative path. A path that would leave the destination (a name with `..` in a manifest of the depot, a link) is never written.
 */
object FilePlacement {
    /** Moves the files of [from] that [include] keeps into [to]. Returns the relative paths placed. */
    fun place(from: File, to: File, include: List<String>, rename: Map<String, String> = emptyMap()): List<String> {
        val root = to.canonicalFile
        to.mkdirs()
        val placed = mutableListOf<String>()
        from.walkTopDown().filter { it.isFile && !it.relativeTo(from).path.startsWith(".") }.forEach { file ->
            val relative = file.relativeTo(from).path.replace(File.separatorChar, '/')
            if (relative.split('/').any { it.startsWith(".") && it == ".DepotDownloader" }) return@forEach
            if (!ManifestValidator.isConfinedRelative(relative) || !PathPattern.anyMatches(relative, include)) return@forEach
            // A folder the port reads under another name is put there under that name.
            val first = relative.substringBefore('/')
            val named = if (relative.contains('/') && first in rename) rename.getValue(first) + relative.removePrefix(first) else relative
            if (!ManifestValidator.isConfinedRelative(named)) return@forEach
            val target = File(root, named).canonicalFile
            if (!target.path.startsWith(root.path + File.separator)) return@forEach
            target.parentFile?.mkdirs()
            if (target.exists()) target.delete()
            if (!file.renameTo(target)) {
                file.copyTo(target, overwrite = true)
                file.delete()
            }
            placed += named
        }
        return placed
    }

    /**
     * Whether the files [include] keeps are in [folder]: for each pattern, the folder it starts with is there and holds something. It is how a
     * game is told to be installed (Half-Life 2 is `hl2/` and `platform/`), whatever put the files there. No pattern: the folder holds something.
     */
    fun isPresent(folder: File, include: List<String>, rename: Map<String, String> = emptyMap()): Boolean {
        fun filled(dir: File) = dir.isDirectory && dir.list()?.isNotEmpty() == true
        if (include.isEmpty()) return filled(folder)
        return include.all { pattern ->
            val first = pattern.substringBefore('/')
            if ('*' in first || '/' !in pattern) {
                // A pattern straight in the folder (`*.pak`): something that matches is there.
                folder.listFiles()?.any { PathPattern.matches(it.name, pattern) } == true
            } else {
                filled(File(folder, rename[first] ?: first))
            }
        }
    }
}
