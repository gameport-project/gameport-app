package app.gameport.core.install

import app.gameport.core.model.InstallError
import app.gameport.core.model.PackageNameMode
import app.gameport.core.model.RenamedPackages
import java.io.File

/**
 * What to do when Android refuses a game because something already holds its package name, while no copy of it is in sight. Android keeps one signature per name for the whole device:
 * a copy installed for another account (the store's, most often) blocks the name for everyone, and an uninstall made here only takes the game off this account. That copy is somebody
 * else's, so it is never removed: the game is installed under GamePort's own name ([RenamedPackages]), which nothing holds.
 */
internal object NameConflict {
    /** How the install Android refused stands. */
    data class Facts(
        /** The name of the APK that was refused. */
        val refused: String,
        /** The player's choice for the name of this game. */
        val mode: PackageNameMode,
        /** The game is on this account under the name GamePort has recorded for it, whichever it is, complete or not. */
        val recordedHere: Boolean,
        /** This account sees a package under the refused name. */
        val seen: Boolean,
        /** The system knows a package under that name for this account although it is not installed: hidden, or removed with its data kept. */
        val known: Boolean,
        /** Only the APK of an installed game was being put right. */
        val apkOnly: Boolean,
    )

    /**
     * Whether the game may take GamePort's name without a word. Never when the player chose to keep the game's own, nor when this account may hold saves of it, which would stay under
     * the old name. A game that already has GamePort's name has no other to take, which is also what makes this happen once.
     */
    fun mayRename(facts: Facts): Boolean =
        facts.mode != PackageNameMode.OFF && !RenamedPackages.isOurs(facts.refused) && !facts.recordedHere && !facts.seen && !facts.known && !facts.apkOnly

    /**
     * What the player is told when the name [refused] is held out of sight. [installed]: the game is on this account, under that name or another. [movedToOurs]: GamePort's name
     * has just become the game's choice, so that the next install takes it.
     */
    fun wayOut(refused: String, mode: PackageNameMode, installed: Boolean, movedToOurs: Boolean = false): InstallError.CopyOutOfSight.Way = when {
        installed -> InstallError.CopyOutOfSight.Way.KEPT
        movedToOurs -> InstallError.CopyOutOfSight.Way.INSTALL_AGAIN
        mode == PackageNameMode.OFF && !RenamedPackages.isOurs(refused) -> InstallError.CopyOutOfSight.Way.NAME_OPTION
        else -> InstallError.CopyOutOfSight.Way.REMOVE
    }

    /** Whether a game that was to go back to its own name, [refused], keeps the one of GamePort's it is installed under ([current]). */
    fun staysRenamed(current: String, refused: String): Boolean = RenamedPackages.isOurs(current) && !RenamedPackages.isOurs(refused)

    /**
     * Whether an install that an earlier GamePort left refused goes on by itself. [lastFailure] is what the event log last said of a failure of the game, null when its lines are gone (they
     * are kept a week): the patched APK that was left waiting then tells enough. [retried]: it was already done for this download.
     */
    fun goesOnByItself(facts: Facts, failed: Boolean, retried: Boolean, lastFailure: String?): Boolean =
        failed && !retried && (lastFailure == null || lastFailure == CONFLICT) && mayRename(facts)

    /**
     * Replaces the patched APKs of [patched] by what [patch] makes of each. The new ones are written in [work] and take the place of the folder once they are all there; the old folder
     * goes to [old]. Cut short, it leaves the old set, or none, and never a mix of the two.
     */
    suspend fun replaceAll(patched: File, apks: List<File>, work: File, old: File, patch: suspend (input: File, output: File) -> Unit): List<File> {
        try {
            check(work.isDirectory || work.mkdirs()) { "Could not make the folder of the patch." }
            apks.forEach { patch(it, File(work, it.name)) }
            check(patched.renameTo(old)) { "Could not put the earlier patch aside." }
            if (!work.renameTo(patched)) {
                old.renameTo(patched)
                error("Could not finish the patched APK.")
            }
            return apks.map { File(patched, it.name) }
        } finally {
            work.deleteRecursively()
            old.deleteRecursively()
        }
    }

    /** How the event log names the refusal: [app.gameport.core.model.InstallError.VersionConflict]. */
    const val CONFLICT = "VersionConflict"
}
