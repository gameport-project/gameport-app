package app.gameport.core.install

import app.gameport.hook.ObbRule
import java.io.File

/**
 * The whole list of the files a download puts beside its game, kept in the download folder while they are placed. The files move out one by one: a placement that is cut short
 * and goes on would otherwise see only the ones that are left, and the game would be written down as having those alone.
 */
internal object PlacementPlan {
    private const val FILE = ".gameport-plan"

    /** Null when no list was kept, or when it cannot be read whole. */
    fun read(directory: File): List<ObbRule.PlanFile>? = runCatching {
        File(directory, FILE).takeIf { it.isFile }?.readLines()?.filter { it.isNotEmpty() }
            ?.map { ObbRule.PlanFile.decode(it) ?: return null }?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** Keeps [plan], written whole or not at all. */
    fun write(directory: File, plan: List<ObbRule.PlanFile>) {
        runCatching {
            val part = File(directory, "$FILE.part")
            part.writeText(plan.joinToString("\n") { it.encode() })
            part.renameTo(File(directory, FILE))
        }
    }

    fun forget(directory: File) {
        File(directory, FILE).delete()
    }
}
