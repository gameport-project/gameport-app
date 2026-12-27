package app.gameport.core.install

import java.io.File

/**
 * Which of the files GamePort keeps for its own work are of no use any more. The work deletes them when it ends, but GamePort can be stopped before (the device goes to sleep,
 * the system needs the memory): a copy of a whole game then stayed for ever, seen by nobody, since the game is installed and plays. Each answer is "yes" only when nothing can
 * still need the files. That a game is installed proves nothing about its data: the files here may be the only copy of it.
 */
internal object LeftoverCleanup {
    /**
     * The download of a game. Kept for one that is not installed (it goes on), left without its data, or whose update was going on. Then it goes only if it holds nothing that
     * belongs beside the game ([nothingToPlace]), or if the game itself has everything ([complete]).
     */
    fun download(installed: Boolean, incomplete: Boolean, hasUpdateMarker: Boolean, running: Boolean, nothingToPlace: Boolean, complete: Boolean): Boolean =
        installed && !incomplete && !hasUpdateMarker && !running && (nothingToPlace || complete)

    /**
     * The expansion files that wait for a game to place them itself. [hasDownload]: something of a download of that game is still there, and goes on with them.
     * [requested]: the game is copying them right now.
     */
    fun staged(incomplete: Boolean, hasDownload: Boolean, requested: Boolean, running: Boolean, complete: Boolean): Boolean =
        !incomplete && !hasDownload && !requested && !running && complete

    /** The copy kept aside while a game is installed over. [allPresent]: the game's folder has each of its files, extra content included, which the game's word does not cover. */
    fun aside(steppingAside: Boolean, running: Boolean, complete: Boolean, allPresent: Boolean): Boolean = !steppingAside && !running && complete && allPresent

    /** The game itself said, since it was last installed, that it has every file Steam lists for this build. */
    fun complete(verdict: ExpansionVerdict?, manifests: Map<Int, Long>?, packageUpdatedAt: Long?): Boolean =
        verdict != null && verdict.state == ExpansionVerdict.State.COMPLETE && verdict.expected > 0 &&
            verdict.manifests == manifests && verdict.packageUpdatedAt == packageUpdatedAt

    /** Each file of [kept] is in [folder], under the same path or, since the naming rule may have renamed it, with the same size. No when [folder] cannot be read. */
    fun allPresent(kept: File, folder: File): Boolean {
        val sizes by lazy { folder.walkTopDown().filter { it.isFile }.map { it.length() }.toSet() }
        return kept.walkTopDown().filter { it.isFile }.all { File(folder, it.relativeTo(kept).path).isFile || it.length() in sizes }
    }

    fun bytesOf(folder: File): Long = folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
