package app.gameport.core.install

import app.gameport.core.model.SavesProof

/**
 * The move of an installed game to another package name. Android makes no link between the two names: they are two games, and what the old one kept is deleted with it. The order is
 * all that protects the player's progress, so it is written here, apart from what each step does. The end of the copy it leaves is in [LeftCopies].
 *
 * [unattended]: several games are moved at once with nobody looking at each. The old copy then stays until the new one is in, so that a confirmation nobody answers never leaves the
 * player without the game, and a game that is open is left alone. Otherwise the player asked for this game: only one on screen is spared, and the old copy goes first when it may, as
 * two copies take room an almost full device does not have. [agreedFor]: the copy whose progress, only on this device, the player agreed to lose; it says nothing of another one.
 * [mayBeRefused]: the system already refused the name to come on this device, so the old copy stays until the new one is in, as in a run.
 */
internal class GameMove(
    private val saves: SavesBeforeRemoval,
    private val leftCopies: LeftCopies,
    private val appId: Int,
    private val packageName: String,
    private val unattended: Boolean,
    private val agreedFor: String?,
    private val mayBeRefused: Boolean = false,
) {
    /** The player agreed to lose what this copy holds alone. */
    val accepted = agreedFor == packageName

    interface Steps {
        /** Removes the old copy before the new one is installed; it may be declined. */
        suspend fun removeOldFirst()

        /** Installs the new copy. [onTurn] is called when the system is about to take it, after the wait behind other installs. True when it is on the device. */
        suspend fun install(onTurn: () -> Unit): Boolean

        /** Writes down that the general setting's disguise is the game's; returns what was written before. */
        fun keepDisguise(kept: Boolean): Boolean

        /** The new copy is the game from now on. */
        suspend fun recordNewCopy()
    }

    sealed interface Result {
        data object Moved : Result

        /** The system did not install the new copy, or the player declined it. */
        data object NotInstalled : Result

        /** Nothing was done: the saves are not known to be on Steam. */
        data class SavesAtRisk(val proof: SavesProof) : Result

        /** Nothing was done: the game is open, and nobody is there to say it may be closed. */
        data object Open : Result
    }

    private class OpenedMeanwhile : Exception()

    private fun inUse() = if (unattended) saves.isOpen(packageName) else saves.isOnScreen(packageName)

    private suspend fun look(): Pair<SavesProof?, Result?> {
        if (unattended && inUse()) return null to Result.Open
        val proof = saves.prove(appId, packageName)
        // The copy may have said that it was open when it was asked.
        if (unattended && inUse()) return null to Result.Open
        return proof to if (copyMayGo(proof, accepted, running = false)) null else Result.SavesAtRisk(proof)
    }

    /** What stops the move, or null. Asked before the patch, which takes a while: the question comes at once. */
    suspend fun stoppedBy(): Result? = look().second

    suspend fun run(steps: Steps): Result {
        // Looked at again after the patch: the game may have been played meanwhile.
        val (proof, stop) = look()
        if (stop != null || proof == null) return stop ?: Result.Open
        // Without the proof the old copy stays until the new one is in, even when the player agreed: an install that fails must not cost them the game.
        if (!unattended && !mayBeRefused && copyMayGo(proof, accepted = false, running = inUse())) steps.removeOldFirst()
        // Written before the install: GamePort can be closed between the two, and the game would lose its disguise at the next patch. It says nothing of a game still under its own name.
        val before = if (unattended) steps.keepDisguise(true) else false
        var installed = false
        try {
            installed = steps.install { if (unattended && inUse()) throw OpenedMeanwhile() }
        } catch (_: OpenedMeanwhile) {
            return Result.Open
        } finally {
            if (unattended && !installed) steps.keepDisguise(before)
        }
        if (!installed) return Result.NotInstalled
        steps.recordNewCopy()
        leftCopies.endAgreed(appId, packageName, agreedFor)
        return Result.Moved
    }

    companion object {
        /** A copy goes when Steam holds its saves, or when the player agreed to lose what it does not hold; never while it is in use. */
        fun copyMayGo(proof: SavesProof, accepted: Boolean, running: Boolean): Boolean = !running && (proof == SavesProof.HELD || accepted)

        /**
         * The name the patch is going to give the copy installed as [current]: [renamed] when GamePort gives it one of its own, its [original] name when it goes back to it
         * ([restored]). It mirrors [app.gameport.core.patch.patches.PackageRenamePatch], which has the last word.
         */
        fun nameToCome(current: String, original: String?, renamed: String?, restored: Boolean): String = when {
            renamed != null -> renamed
            restored -> original ?: current
            else -> current
        }
    }
}
