package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.VerifyFile
import java.io.File

/** Takes a copy of a game the player brought: found, checked, and copied to the folder the port reads. The copy is only read. */
internal class ManualImport(private val journal: PlacementJournal, private val placer: PortPlacer, private val room: (File) -> Long = File::getUsableSpace) {
    /** What is wrong, or null when the game is where the port reads it. [expected]: the files Steam lists for the game, when they can be read. */
    fun run(
        portId: String,
        source: DataSource,
        folder: File,
        portFolder: File,
        expected: Map<String, Set<Long>>?,
        margin: Long,
        demos: List<VerifyFile> = emptyList(),
        check: () -> Unit = {},
        onBytes: (Placement) -> (Long) -> Unit = { {} },
    ): PortError? {
        val game = ManualFiles.locate(folder, source, portFolder = portFolder) ?: return PortError.MANUAL_NOT_FOUND
        if (FilePlacement.same(game, portFolder)) return alreadyThere(portId, source, portFolder, expected, demos)
        if (ManualFiles.check(game, source, expected, demos = demos, portFolder = portFolder) is ManualFiles.Check.Missing) return PortError.MANUAL_INCOMPLETE
        val items = FilePlacement.plan(game, portFolder, source.include, source.rename)
        if (items.isEmpty()) return PortError.MANUAL_NOT_FOUND
        if (FilePlacement.overlaps(items, game, portFolder)) return PortError.MANUAL_OVERLAP
        if (!portFolder.isDirectory) portFolder.mkdirs()
        if (FilePlacement.roomToCopy(items, portFolder) + margin > room(portFolder)) return PortError.NOT_ENOUGH_SPACE
        val placement = Placement(portId, source.id, game.path, manual = true, items.map { PlannedFile(it.source, it.path, it.size) })
        placer.begin(placement)
        placer.carryOut(placement, portFolder, check, onBytes(placement))
        return null
    }

    /** The game is in the folder the port reads: nothing is copied, it is only written down. */
    private fun alreadyThere(portId: String, source: DataSource, portFolder: File, expected: Map<String, Set<Long>>?, demos: List<VerifyFile>): PortError? {
        val unfinished = journal.get(portId, source.id)
        val files = FilePlacement.planInPlace(portFolder, source.include, source.rename)
        if (files.isEmpty()) return PortError.MANUAL_NOT_FOUND
        // Files GamePort was stopped while placing are not taken for a game: each must have its size, by what was written down then or by Steam's list.
        val allPlaced = unfinished != null && !unfinished.resumable && unfinished.files.isNotEmpty() && unfinished.files.all { File(portFolder, it.path).length() == it.size }
        if (unfinished != null && !allPlaced && expected == null) return PortError.MANUAL_INCOMPLETE
        if (!allPlaced && ManualFiles.check(portFolder, source, expected, source.rename, exact = unfinished != null, demos = demos) is ManualFiles.Check.Missing) return PortError.MANUAL_INCOMPLETE
        placer.inPlace(Placement(portId, source.id, portFolder.path, manual = true, files.map { PlannedFile(it.source, it.path, it.size) }), portFolder)
        return null
    }
}
