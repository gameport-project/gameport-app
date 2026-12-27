package app.gameport.core.install

import app.gameport.core.model.SavesProof

/**
 * Sends the saves of a game to Steam before its copy on the device is removed (when the game is installed again under another name): what the game kept in its own folder
 * goes with it. Provided by the part of GamePort that talks to Steam Cloud.
 */
interface SavesBeforeRemoval {
    /**
     * Asks the copy of the game [appId] installed as [packageName] to send its saves now, waits a short while for it, and says what is known of them after that. The copy may be the
     * game, or one left behind under its other name. Never fails. The game's own word is no proof: it says it is done even when Steam refused its saves, or when they differ on both sides.
     */
    suspend fun prove(appId: Int, packageName: String): SavesProof

    /** True while the copy installed as [packageName] is on screen. */
    fun isOnScreen(packageName: String): Boolean

    /** True while the copy is on screen or left open behind something else, as far as GamePort knows: it may be gone back to, so GamePort does not close it by itself. */
    fun isOpen(packageName: String): Boolean
}
