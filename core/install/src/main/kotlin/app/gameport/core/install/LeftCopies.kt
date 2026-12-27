package app.gameport.core.install

import app.gameport.core.model.SavesProof
import app.gameport.core.model.SavesQuestion
import java.util.concurrent.ConcurrentHashMap

/** The copies the player chose to leave on the device, by game, with the name of the copy: they are not looked at again until the player asks. Kept on disk. */
internal interface KeptCopies {
    operator fun get(appId: Int): String?

    fun keep(appId: Int, packageName: String)

    fun forget(appId: Int)
}

/**
 * The end of the copies a move left under the old name of a game, at once or long after. What a copy kept goes with it, and it may have been played since: its saves are looked at
 * again each time, which starts its process, so it is not done without need.
 */
internal class LeftCopies(
    private val saves: SavesBeforeRemoval,
    private val kept: KeptCopies,
    /** Puts a question on the page of the game, or takes it off. */
    private val ask: (appId: Int, question: SavesQuestion?) -> Unit,
    private val note: (appId: Int, text: String) -> Unit,
    private val isInstalled: (packageName: String) -> Boolean,
    /** Asks the system to remove a copy; false when it is still there after that. */
    private val remove: suspend (appId: Int, packageName: String) -> Boolean,
) {
    /** What the copy is looked at for. */
    enum class Reason {
        /** GamePort came to the front. */
        FRONT,

        /** The page of the game was opened, where the player is there to confirm. */
        PAGE,

        /** The player asked for it, or the copy is the one of a move they have just asked for. */
        PLAYER,
    }

    private val underWay: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    /** The copies whose removal the system or the player declined: tried again when the page of the game is opened, not each time GamePort comes to the front. */
    private val declined: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    /** The copies a question is waiting for: the answer decides, and the copy is not started again meanwhile. */
    private val waiting: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    /** The copy goes if Steam holds its saves; else it stays, and the player is asked. */
    suspend fun end(appId: Int, packageName: String, reason: Reason) = end(appId, packageName, reason, accepted = false)

    /** The player agreed to lose what the copy [agreedFor] holds alone: any other copy is looked at first. */
    suspend fun endAgreed(appId: Int, packageName: String, agreedFor: String?) = end(appId, packageName, Reason.PLAYER, accepted = packageName == agreedFor)

    private suspend fun end(appId: Int, packageName: String, reason: Reason, accepted: Boolean) {
        if (!isInstalled(packageName)) return
        val byItself = reason != Reason.PLAYER
        if (byItself && (appId in waiting || kept[appId] == packageName)) return
        if (reason == Reason.FRONT && appId in declined) return
        // By itself GamePort closes nothing the player may go back to.
        fun inUse() = if (byItself) saves.isOpen(packageName) else saves.isOnScreen(packageName)
        if (inUse()) return
        if (!underWay.add(appId)) return
        try {
            val proof = if (accepted) null else saves.prove(appId, packageName)
            if (inUse()) return
            if (proof != null && !GameMove.copyMayGo(proof, accepted, running = false)) {
                note(appId, "the copy installed as $packageName stays: its saves are not known to be on Steam ($proof)")
                // Without a connection nothing was asked of the copy: it is looked at again once there is one, and a question nobody is there to read is not put.
                if (proof != SavesProof.OFFLINE) waiting.add(appId)
                if (proof != SavesProof.OFFLINE || reason != Reason.FRONT) ask(appId, SavesQuestion(proof, oldCopy = true, packageName))
                return
            }
            forget(appId)
            if (!remove(appId, packageName)) declined.add(appId)
        } finally {
            underWay.remove(appId)
        }
    }

    /** The player leaves the copy where it is: remembered, so that nothing is asked again by itself. */
    fun leave(appId: Int, packageName: String) {
        forget(appId)
        kept.keep(appId, packageName)
    }

    /** A new move, or the game is gone: what was answered about an earlier copy no longer holds. */
    fun forget(appId: Int) {
        waiting.remove(appId)
        declined.remove(appId)
        kept.forget(appId)
        ask(appId, null)
    }

    companion object {
        /**
         * The name of the copy a move left behind, or null. [current] is the game's copy, [original] the name its APK came with when GamePort changed it, [ours] the name of GamePort's
         * own, looked for only when the player went back to the game's own name ([keepsOwnName]). A name recorded for another game (a demo and its game can share one) is that game's.
         */
        fun leftBehind(appId: Int, current: String, original: String?, ours: String, keepsOwnName: Boolean, recorded: Map<Int, String>): String? {
            val old = original ?: ours.takeIf { keepsOwnName } ?: return null
            return old.takeIf { it != current && recorded.none { (id, name) -> id != appId && name == old } }
        }
    }
}
