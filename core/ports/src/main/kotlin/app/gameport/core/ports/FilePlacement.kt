package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.ManifestValidator
import app.gameport.core.catalog.PathPattern
import app.gameport.core.catalog.VerifyFile
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** There is not enough room to write the next file: what was written before it stays. */
class NoRoomException : IOException("not enough free space")

/**
 * Puts the files a port needs where it reads them: from the folder a game was downloaded to, or from a copy of the player's, only those the
 * manifest keeps, under the same relative path. A path that would leave the destination (a name with `..` in a manifest of the depot, a link) is
 * never written. A file appears under its name only once it is whole: what is copied is written under a temporary name first.
 */
object FilePlacement {
    /** One file to place: [source] in the folder it comes from, [path] in the folder the port reads, and its size. */
    data class Item(val source: String, val path: String, val size: Long)

    private const val TEMPORARY = ".gpart"
    private const val SAMPLE = 64L * 1024

    /** The files of [from] that [include] keeps, with where each goes in [to]. Nothing is written. */
    fun plan(from: File, to: File, include: List<String>, rename: Map<String, String> = emptyMap()): List<Item> = filesOf(from).mapNotNull { (relative, file) ->
        if (!ManifestValidator.isConfinedRelative(relative) || !PathPattern.anyMatches(relative, include)) return@mapNotNull null
        // A folder the port reads under another name is put there under that name.
        val named = renamed(relative, rename)
        if (!ManifestValidator.isConfinedRelative(named) || targetOf(to, named) == null) return@mapNotNull null
        Item(relative, named, file.length())
    }.toList()

    /** The files of a game that is in [folder], the one the port reads, already: a folder renamed for the port is looked for under its new name only. */
    fun planInPlace(folder: File, include: List<String>, rename: Map<String, String> = emptyMap()): List<Item> {
        val back = rename.entries.filter { it.value.isNotEmpty() }.associate { (from, to) -> to to from }
        // A folder dropped when the files were placed: what is straight in the folder of the port was in it.
        val dropped = rename.entries.filter { it.value.isEmpty() }.map { it.key }
        return filesOf(folder).mapNotNull { (path, file) ->
            val first = path.substringBefore('/')
            // The folder of this name is another game's.
            if (rename.keys.any { it.equals(first, ignoreCase = true) } && first !in back) return@mapNotNull null
            val names = if (first in back && '/' in path) listOf(renamed(path, back)) else listOf(path) + dropped.map { "$it/$path" }
            if (names.none { PathPattern.anyMatches(it, include) }) null else Item(path, path, file.length())
        }.toList()
    }

    /** The paths of the files of a download. */
    fun pathsOf(folder: File): List<String> = filesOf(folder).map { it.first }.toList()

    private fun filesOf(folder: File): Sequence<Pair<String, File>> = folder.walkTopDown().filter { it.isFile && !it.name.endsWith(TEMPORARY) }
        .map { it.relativeTo(folder).path.replace(File.separatorChar, '/') to it }
        .filter { (path, _) -> !path.startsWith(".") && ".DepotDownloader" !in path.split('/') }

    /** [path] as the port reads it: its first folder under its new name, or without it when the new name is empty. */
    fun renamed(path: String, rename: Map<String, String>): String {
        val first = path.substringBefore('/')
        val to = rename.entries.firstOrNull { it.key.equals(first, ignoreCase = true) }?.value.takeIf { '/' in path } ?: return path
        return if (to.isEmpty()) path.substringAfter('/') else to + path.removePrefix(first)
    }

    /**
     * The files of [source] that are in the folder of the port under the folder the port does not read (Quake II's `baseq2`), where an earlier GamePort put them, and that
     * are not where it does. A demo the port wrote in their place ([VerifyFile.demoSizeBytes]) gives way, any other file there is the player's and stays.
     */
    fun misplaced(folder: File, source: DataSource, verify: List<VerifyFile>): List<Item> {
        return source.rename.filterValues { it.isEmpty() }.keys.flatMap { dropped ->
            File(folder, dropped).walkTopDown().filter { it.isFile && !it.name.endsWith(TEMPORARY) }.map { it.relativeTo(folder).path.replace(File.separatorChar, '/') to it.length() }.toList()
        }.filter { (path, _) -> ManifestValidator.isConfinedRelative(path) && PathPattern.anyMatches(path, source.include) }.mapNotNull { (path, size) ->
            val goes = renamed(path, source.rename)
            val there = File(folder, goes)
            val sizes = demoSizes(verify, goes)
            if (size in sizes || targetOf(folder, goes) == null || (there.exists() && there.length() !in sizes)) null else Item(path, goes, size)
        }
    }

    /** The sizes the file at [path] has when it is only a demo. The storage does not tell upper from lower case, and neither does this. */
    fun demoSizes(verify: List<VerifyFile>, path: String): List<Long> = verify.filter { it.path.equals(path, ignoreCase = true) }.flatMap { it.demoSizeBytes }

    /** Where [path] is in [folder], or null when it would be outside. */
    internal fun targetOf(folder: File, path: String): File? {
        val root = folder.canonicalFile
        return File(root, path).canonicalFile.takeIf { it.path.startsWith(root.path + File.separator) }
    }

    /** Whether the two names are the same file or folder: by what the storage says, since it can have several names for one (links, upper and lower case). */
    fun same(a: File, b: File): Boolean = a.canonicalPath == b.canonicalPath || (a.exists() && b.exists() && Files.isSameFile(a.toPath(), b.toPath()))

    /** Whether placing [items] would write over a file it takes: the two folders are one inside the other. The storage may not tell upper from lower case, so neither does this. */
    fun overlaps(items: List<Item>, from: File, to: File): Boolean {
        val sources = items.map { File(from, it.source).canonicalPath.lowercase() }.toHashSet()
        return items.any { File(to, it.path).canonicalPath.lowercase() in sources }
    }

    /** The room [items] take in [to] when they are copied: what they add, and the largest once more, as a file is replaced only when the new one is whole. */
    fun roomToCopy(items: List<Item>, to: File): Long =
        (items.sumOf { it.size } - items.sumOf { File(to, it.path).length() }).coerceAtLeast(0L) + largest(items)

    fun largest(items: List<Item>): Long = items.maxOfOrNull { it.size } ?: 0L

    /**
     * Puts [items] of [from] in [to]. With [move] each leaves [from] once it is placed; otherwise [from] is only read. [check] is called often and stops the work by
     * throwing; [onBytes] is told what has been done so far.
     */
    fun put(items: List<Item>, from: File, to: File, move: Boolean, room: (File) -> Long = File::getUsableSpace, check: () -> Unit = {}, onBytes: (Long) -> Unit = {}) {
        var done = 0L
        for (item in items) {
            check()
            val source = File(from, item.source)
            val target = targetOf(to, item.path) ?: continue
            // What is moved leaves its folder: only a file that is really in it.
            if (move && targetOf(from, item.source) == null) throw IOException("${item.source} is not in the folder it is taken from")
            // Already where it goes: neither written nor removed.
            if (!(target.exists() && same(source, target))) {
                val folder = target.parentFile ?: throw IOException("no folder for ${item.path}")
                if (!folder.isDirectory && !folder.mkdirs() && !folder.isDirectory) throw IOException("the folder of ${item.path} cannot be made")
                // On the same storage a move is one step, which replaces the file that is there.
                if (!move || !source.renameTo(target)) {
                    copy(source, target, room, check) { onBytes(done + it) }
                    if (move) source.delete()
                }
            }
            done += item.size
            onBytes(done)
        }
    }

    private fun copy(source: File, target: File, room: (File) -> Long, check: () -> Unit, onBytes: (Long) -> Unit) {
        val folder = target.parentFile!!
        val temporary = File(folder, target.name + TEMPORARY)
        temporary.delete()
        if (source.length() > room(folder)) throw NoRoomException()
        try {
            var written = 0L
            source.inputStream().use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        check()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        onBytes(written)
                    }
                }
            }
            if (temporary.length() != source.length()) throw IOException("${target.name} was not written whole")
            // Some storages do not rename over a file.
            if (!temporary.renameTo(target) && !(target.delete() && temporary.renameTo(target))) throw IOException("${target.name} could not be put in place")
        } finally {
            temporary.delete()
        }
    }

    /** Moves the files of [from] that [include] keeps into [to]. Returns the relative paths placed. */
    fun place(from: File, to: File, include: List<String>, rename: Map<String, String> = emptyMap()): List<String> =
        plan(from, to, include, rename).also { put(it, from, to, move = true) }.map { it.path }

    /** Whether [cut] is a copy of [whole] that was stopped on the way: shorter, and the same as far as its beginning and its end tell. An empty file tells nothing. */
    fun isBeginningOf(cut: File, whole: File): Boolean {
        val length = cut.length()
        if (!cut.isFile || length == 0L || length >= whole.length()) return false
        val size = minOf(length, SAMPLE).toInt()
        fun sample(file: File, at: Long) = java.io.RandomAccessFile(file, "r").use { input -> ByteArray(size).also { input.seek(at); input.readFully(it) } }
        return runCatching { listOf(0L, length - size).all { sample(cut, it).contentEquals(sample(whole, it)) } }.getOrDefault(false)
    }

    /** Removes what a copy that was cut off left under a temporary name next to the files of [items]. */
    fun removeTemporary(items: List<Item>, to: File) = items.forEach { targetOf(to, it.path + TEMPORARY)?.delete() }

    /**
     * Whether the files [include] keeps are in [folder]: for each pattern, the folder it starts with is there and holds something. It is how a
     * game is told to be installed (Half-Life 2 is `hl2/` and `platform/`), whatever put the files there. No pattern: the folder holds something.
     */
    fun isPresent(folder: File, include: List<String>, rename: Map<String, String> = emptyMap()): Boolean {
        fun filled(dir: File) = dir.isDirectory && dir.list()?.isNotEmpty() == true
        if (include.isEmpty()) return filled(folder)
        return include.all { pattern ->
            val first = pattern.substringBefore('/')
            if ('/' in pattern && rename[first]?.isEmpty() == true) isPresent(folder, listOf(pattern.substringAfter('/')))
            else if ('*' in first || '/' !in pattern) {
                // A pattern straight in the folder (`*.pak`): something that matches is there.
                folder.listFiles()?.any { PathPattern.matches(it.name, pattern) } == true
            } else {
                filled(File(folder, rename[first] ?: first))
            }
        }
    }
}
