package app.gameport.core.install

import android.content.Context
import app.gameport.core.model.GameEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The engine of the installed games (see [GameEngineFinder]), read once for each installed version of a game and kept. To be asked off the main thread: the first time reads the game's files. */
@Singleton
class GameEngines @Inject constructor(@ApplicationContext private val context: Context, private val packages: PackageGateway) {
    private val kept by lazy { EngineCache(File(context.filesDir, "game-engine")) }

    /**
     * The engine of [packageName], or null when it is not known. Never fails. Without [search], what would take a long reading is left out (see [GameEngineFinder.find]): what is asked while a
     * game loads.
     */
    fun of(packageName: String, search: Boolean = true): GameEngine? = runCatching {
        kept.of(packageName, packages.lastUpdateTimeOf(packageName)) { GameEngineFinder.find(packages.apkFilesOf(packageName), { packages.metaDataString(packageName, it) }, search) }
    }.getOrNull()

    /** Lets go of what is kept for a game that was uninstalled. */
    fun forget(packageName: String) = kept.forget(packageName)

    /** Lets go of what is kept for every package that is not one of [packageNames]. */
    fun keepOnly(packageNames: Set<String>) = kept.keepOnly(packageNames)
}

/** What was found for each package, one small file each, good for the update of the package it was read from. What could not be read whole is not kept, so it is read again the next time. */
internal class EngineCache(private val folder: File) {
    @Synchronized
    fun of(packageName: String, updated: Long?, find: () -> GameEngineFinder.Found): GameEngine? {
        val file = File(folder, packageName)
        val mark = updated?.let { "${GameEngineFinder.REVISION} $it" }
        if (mark != null) runCatching { file.takeIf { it.isFile }?.readLines() }.getOrNull()?.let { lines ->
            // The mark is also the last line: a file that was cut is not taken.
            if (lines.size == 4 && lines.first() == mark && lines.last() == mark) return lines[1].ifEmpty { null }?.let { GameEngine(it, lines[2].ifEmpty { null }) }
        }
        val found = find()
        if (mark != null && found.complete) runCatching {
            folder.mkdirs()
            file.writeText(listOf(mark, found.engine?.name.orEmpty(), found.engine?.version.orEmpty(), mark).joinToString("\n"))
        }
        return found.engine
    }

    @Synchronized
    fun forget(packageName: String) {
        runCatching { File(folder, packageName).delete() }
    }

    @Synchronized
    fun keepOnly(packageNames: Set<String>) {
        runCatching { folder.listFiles()?.filter { it.name !in packageNames }?.forEach { it.delete() } }
    }
}
