package app.gameport.core.ports

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The files of a game on their way to the folder a port reads, written down before the first is touched and forgotten once the last is there: as long as
 * it is kept, the game is not whole, whatever the folder looks like.
 */
@Serializable
data class Placement(
    val portId: String,
    val sourceId: String,
    /** The folder the files come from. */
    val from: String,
    /** They are a copy of the player's, which is only read. Otherwise GamePort downloaded them and moves them. */
    val manual: Boolean,
    val files: List<PlannedFile> = emptyList(),
    /** What the files were downloaded from: the manifest of each depot. */
    val depots: Map<Int, Long> = emptyMap(),
    /** GamePort goes on with it by itself when it is opened. Not after a failure or a cancel: the player asks again. */
    val automatic: Boolean = true,
    /** The files are still in [from] as written here. Not once they are being downloaded again. */
    val resumable: Boolean = true,
    /** The files were in the folder of the port already ([from]), where it does not read them: they change place, and nothing else is known of them. */
    val moved: Boolean = false,
)

@Serializable
data class PlannedFile(val source: String, val path: String, val size: Long)

/** Keeps the [Placement]s, one file each in [folder]. */
class PlacementJournal(private val folder: File) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun fileOf(portId: String, sourceId: String) = File(folder, OwnedFolders.noteName(portId, sourceId) + SUFFIX)

    @Synchronized
    fun write(placement: Placement) {
        folder.mkdirs()
        val file = fileOf(placement.portId, placement.sourceId)
        val temporary = File(folder, file.name + ".new")
        temporary.writeText(json.encodeToString(Placement.serializer(), placement))
        if (!temporary.renameTo(file)) throw java.io.IOException("the placement could not be written down")
    }

    fun isUnfinished(portId: String, sourceId: String): Boolean = fileOf(portId, sourceId).exists()

    /** A note that cannot be read still says that the game is not whole. */
    @Synchronized
    fun get(portId: String, sourceId: String): Placement? = fileOf(portId, sourceId).takeIf { it.exists() }?.let { file ->
        runCatching { json.decodeFromString(Placement.serializer(), file.readText()) }.getOrNull()
            ?: Placement(portId, sourceId, from = "", manual = false, automatic = false, resumable = false)
    }

    fun all(): List<Placement> = folder.list().orEmpty().filter { it.endsWith(SUFFIX) }.mapNotNull { name ->
        val ids = name.removeSuffix(SUFFIX).split('.', limit = 2)
        if (ids.size == 2 && ids.all(app.gameport.core.catalog.ManifestValidator::isId)) get(ids[0], ids[1]) else null
    }

    fun of(portId: String): List<Placement> = all().filter { it.portId == portId }

    @Synchronized
    fun forget(portId: String, sourceId: String) {
        fileOf(portId, sourceId).delete()
    }

    private companion object {
        const val SUFFIX = ".json"
    }
}

/** Carries out the [Placement]s: each is written down, done, then handed to [record] before it is forgotten, so that a cut at any moment is seen and gone on with. */
class PortPlacer(private val journal: PlacementJournal, private val room: (File) -> Long = File::getUsableSpace, private val record: (Placement, File, List<Pair<String, Long>>) -> Unit) {
    fun begin(placement: Placement) = journal.write(placement)

    fun carryOut(placement: Placement, to: File, check: () -> Unit = {}, onBytes: (Long) -> Unit = {}) =
        carryOut(placement, placement.files, to, check, onBytes)

    private fun carryOut(placement: Placement, left: List<PlannedFile>, to: File, check: () -> Unit, onBytes: (Long) -> Unit) {
        FilePlacement.put(left.map { FilePlacement.Item(it.source, it.path, it.size) }, File(placement.from), to, move = !placement.manual, room, check, onBytes)
        val wrong = placement.files.firstOrNull { File(to, it.path).length() != it.size || !File(to, it.path).isFile }
        if (wrong != null) throw java.io.IOException("${wrong.path} is not whole after it was placed")
        written(placement, to)
    }

    private fun written(placement: Placement, to: File) {
        record(placement, to, placement.files.map { it.path to it.size })
        journal.forget(placement.portId, placement.sourceId)
    }

    /** The files are there already: only written down. */
    fun inPlace(placement: Placement, folder: File) = written(placement, folder)

    /**
     * Goes on with a placement that was cut off. False when it cannot be: files are neither where they come from nor where they go. A file of the player's copy is copied
     * again whatever is there, since the one there may be the one it was to replace.
     */
    fun resume(placement: Placement, to: File, check: () -> Unit = {}, onBytes: (Long) -> Unit = {}): Boolean {
        if (!placement.resumable || placement.files.isEmpty()) return false
        val from = File(placement.from)
        val (left, gone) = placement.files.partition { File(from, it.source).let { file -> file.isFile && file.length() == it.size } }
        if (placement.manual && gone.isNotEmpty()) return false
        if (gone.any { File(from, it.source).exists() || !File(to, it.path).isFile || File(to, it.path).length() != it.size }) return false
        FilePlacement.removeTemporary(placement.files.map { FilePlacement.Item(it.source, it.path, it.size) }, to)
        carryOut(placement, left, to, check, onBytes)
        return true
    }
}
