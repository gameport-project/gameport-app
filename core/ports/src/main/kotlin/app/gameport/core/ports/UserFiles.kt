package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.PathPattern
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.VerifyFile
import java.io.File

/** Whether files the player has to bring are there. UNKNOWN: the port keeps them where GamePort cannot look. */
enum class Provided { FOUND, MISSING, UNKNOWN }

/** Files a port needs, that only the player can bring, and that are not known to be there. */
data class PortNeed(val source: DataSource, val state: Provided)

/** A game put in place without [file], which the port needs. [alsoIn] is a game of the port that has it, when another one does. */
data class LackingFile(val file: String, val alsoIn: DataSource?)

/** The files a port needs that do not come from Steam (a ROM, a disc, a folder): GamePort neither has them nor asks for them, it only says what is missing. */
object UserFiles {
    /**
     * What is still to be brought for [manifest], with the games of Steam in [present] on the device. [folder] is where the port reads, null when GamePort cannot know,
     * and [readable] whether it can look into it.
     */
    fun missing(manifest: PortManifest, present: Set<String>, folder: File?, readable: Boolean): List<PortNeed> {
        val data = manifest.data ?: return emptyList()
        val yours = data.sources.filter { it.type != "steam" }
        if (yours.isEmpty()) return emptyList()
        val states = yours.associateWith { stateOf(it, data.verify, yours.size == 1 || data.anyOf.isNotEmpty(), folder, readable) }
        val required = yours.filter { it.required && it.id !in data.anyOf }
        // One of several is enough: a game of Steam that is there does as well as the files of the player.
        val choice = yours.filter { it.id in data.anyOf }.takeIf { some -> data.anyOf.none { it in present } && some.none { states[it] == Provided.FOUND } }.orEmpty()
        return (required + choice).filter { states[it] != Provided.FOUND }.map { PortNeed(it, states.getValue(it)) }
    }

    /** [proves]: the files the manifest verifies are those of this source. */
    private fun stateOf(source: DataSource, verify: List<VerifyFile>, proves: Boolean, folder: File?, readable: Boolean): Provided {
        if (folder == null) return Provided.UNKNOWN
        val found = when {
            verify.isNotEmpty() && proves -> verify.all { isTheGame(folder, it) }
            source.filenamePattern != null -> {
                val pattern = runCatching { Regex(source.filenamePattern.orEmpty()) }.getOrNull() ?: return Provided.UNKNOWN
                folder.walkTopDown().maxDepth(DEPTH).take(LOOKED_AT).any { it.isFile && pattern.containsMatchIn(it.name) }
            }
            else -> return Provided.UNKNOWN
        }
        return if (found) Provided.FOUND else if (readable) Provided.MISSING else Provided.UNKNOWN
    }

    /** The key files of [source] that are not in [folder], the one of the port, whichever game brought them there: without one the port does not have the game. */
    fun missingKeyFiles(source: DataSource, verify: List<VerifyFile>, folder: File): List<String> =
        source.keyFiles.map { FilePlacement.renamed(it, source.rename) }.filterNot { isTheGame(folder, VerifyFile(it, FilePlacement.demoSizes(verify, it))) }

    /** What [source] lacks in [folder], or null when it has its key files. [taken]: the games that are there already, or were asked for with it, and did not bring it. */
    fun lacking(data: app.gameport.core.catalog.DataSpec, source: DataSource, folder: File, taken: Set<String>): LackingFile? {
        val file = missingKeyFiles(source, data.verify, folder).firstOrNull() ?: return null
        return LackingFile(file, data.sources.firstOrNull { it.id != source.id && it.type == "steam" && it.id !in taken && it.include.any { pattern -> PathPattern.matches(file, pattern) } })
    }

    /** Whether the file is there and is the game's, not the demo a port writes under the same name. */
    fun isTheGame(folder: File, file: VerifyFile): Boolean = File(folder, file.path).let { it.isFile && it.length() !in file.demoSizeBytes }

    private const val DEPTH = 4
    private const val LOOKED_AT = 5_000
}
