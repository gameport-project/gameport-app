package app.gameport.core.sync

import app.gameport.core.model.SavesProof

/**
 * What a look at Steam Cloud says of the saves of a copy about to be removed. [local] and [cloud] are the files of each side by their place on the device, with their SHA-1, and
 * [agreed] what both held the last time they were the same. [uncovered] is how many files Steam holds in a place no rule covers: the copy may have some there that nobody sees.
 *
 * No save seen in the copy is no proof, even when Steam has some: another Steam account of this device may keep its own in a folder of its own, which this account's rules do not name.
 * [steamChosen]: the player chose Steam's saves over the ones of this device, which were not brought in yet: they are asked before a copy goes, and nothing was sent.
 * It does not follow what the sync would do ([SyncPlanner]): a cloud that lists nothing any more, or an odd answer read as an
 * empty one, asks for the saves of the device to be deleted, which is the very thing to avoid.
 */
internal fun savesProof(local: Map<String, String>, cloud: Map<String, String>, agreed: Map<String, String>?, uncovered: Int, steamChosen: Boolean = false): SavesProof = when {
    steamChosen || uncovered > 0 -> SavesProof.NOT_HELD
    local.isEmpty() -> SavesProof.NONE_SEEN
    // The same file, or one both sides had already and that only Steam's side has replaced since.
    local.all { (rel, sha1) -> cloud[rel] == sha1 || (rel in cloud && agreed?.get(rel) == sha1) } -> SavesProof.HELD
    else -> SavesProof.NOT_HELD
}

/**
 * Asks a copy to send its saves and reads what that look came to. [ask] is true when the copy answered, [proof] is what its look at Steam Cloud came to, null when it did not come to
 * its end. A game patched by an earlier GamePort whose process is already there answers without looking when its saves did not change since it last sent them: nothing is
 * supposed from that, and its process is not closed, as the player may have left the game open.
 */
internal suspend fun askForProof(online: () -> Boolean, ask: suspend () -> Boolean, proof: () -> SavesProof?): SavesProof {
    if (!online()) return SavesProof.OFFLINE
    val answered = ask()
    return proof() ?: if (answered) SavesProof.NOT_LOOKED else SavesProof.NO_ANSWER
}

/** The copies that said, when they were asked for their saves, that they are more than a process started for that: the player may go back to them. Known for a while, as nothing says when it ends. */
internal class OpenAnswers {
    private val saidAt = HashMap<String, Long>()

    @Synchronized
    fun answered(packageName: String, open: Boolean, now: Long) {
        if (open) saidAt[packageName] = now else saidAt.remove(packageName)
    }

    @Synchronized
    fun isOpen(packageName: String, now: Long): Boolean = saidAt[packageName]?.let { now - it < KNOWN_FOR_MS } == true

    private companion object {
        const val KNOWN_FOR_MS = 120_000L
    }
}
