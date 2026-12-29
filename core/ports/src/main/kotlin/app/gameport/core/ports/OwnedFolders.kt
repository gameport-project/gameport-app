package app.gameport.core.ports

import app.gameport.core.catalog.ManifestValidator
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * The folders GamePort makes for its work on the ports, one for each in a folder of its own. Nothing is removed that is not strictly inside, by where it really is once
 * the links are followed: the ids come from a catalog that is downloaded, and this does not rely on their having been checked.
 */
object OwnedFolders {
    /** The folder [name] straight in [root], or null when the name leads anywhere else, by itself or by a link. */
    fun child(root: File, name: String): File? {
        if (name.isEmpty() || name == "." || name == ".." || '/' in name || '\\' in name) return null
        val place = File(root.canonicalFile, name)
        return place.takeIf { it.canonicalFile == it }
    }

    /** Whether [file] is really in [root], and is not [root] itself. */
    fun isInside(root: File, file: File): Boolean = file.canonicalPath.startsWith(root.canonicalPath + File.separator)

    /** Whether [folder] is one of those made for the port [portId] in one of [roots]. */
    fun isOf(portId: String, folder: File, roots: List<File>): Boolean =
        ManifestValidator.isId(portId) && roots.any { root -> child(root, portId)?.let { isInside(it, folder) } == true }

    /** Removes the folder [name] of [root] with what it holds. False, and nothing is touched, when it is not straight in it. */
    fun removeChild(root: File, name: String): Boolean = child(root, name)?.let(::removeTree) != null

    /**
     * Removes the downloads of the game [sourceId] of the port, when [from], the folder its files were taken from, is in them: the game can be a folder further in what was
     * downloaded. False, and nothing is touched, when it is not.
     */
    fun removeAround(portId: String, sourceId: String, from: File, roots: List<File>): Boolean {
        if (!ManifestValidator.isId(portId) || !ManifestValidator.isId(sourceId)) return false
        val place = roots.mapNotNull { root -> child(root, portId)?.let { child(it, sourceId) } }.firstOrNull { it.canonicalPath == from.canonicalPath || isInside(it, from) } ?: return false
        removeTree(place)
        return true
    }

    /** A link is removed, never what it leads to. */
    private fun removeTree(folder: File) {
        if (!folder.exists()) return
        runCatching {
            Files.walkFileTree(folder.toPath(), object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult = remove(file)
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult = remove(dir)

                private fun remove(path: Path): FileVisitResult {
                    path.toFile().delete()
                    return FileVisitResult.CONTINUE
                }
            })
        }
    }

    /**
     * Whether the files of [placement] may leave the folder they are in for [to], the one the port reads: they are in the downloads GamePort made for that port, or they only
     * change place in the folder of the port. A copy of the player's is only read.
     */
    fun mayTake(placement: Placement, to: File, roots: List<File>): Boolean = when {
        placement.manual -> true
        placement.moved -> FilePlacement.same(File(placement.from), to)
        else -> isOf(placement.portId, File(placement.from), roots)
    }

    /** The name of what is written down about a game of a port. Both ids are in the name of a file: nothing but an id is taken. */
    fun noteName(portId: String, sourceId: String): String {
        require(ManifestValidator.isId(portId) && ManifestValidator.isId(sourceId)) { "not an id" }
        return "$portId.$sourceId"
    }
}
