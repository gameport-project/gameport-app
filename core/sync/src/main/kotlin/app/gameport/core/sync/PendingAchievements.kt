package app.gameport.core.sync

import java.io.File
import kotlinx.serialization.json.Json

/** Achievements of a game that wait for Steam. [account]: whose they are, 0 when it is not known (kept by an earlier version, or while nobody was signed in). */
internal data class WaitingAchievements(val account: Long, val appId: Int, val names: List<String>)

/** The achievements to add to the Steam account, in a file until Steam answered: GamePort can be stopped at any moment. */
internal class PendingAchievements(private val store: File) {
    /** False when they could not be written down: they are not kept then. */
    @Synchronized
    fun add(account: Long, appId: Int, names: List<String>): Boolean = runCatching {
        val all = load().toMutableMap()
        val key = key(account, appId)
        val together = (all[key].orEmpty() + names).distinct()
        if (together != all[key]) save(all.also { it[key] = together })
    }.isSuccess

    /** What can be sent while [account] is signed in: never what another one unlocked. */
    @Synchronized
    fun of(account: Long): List<WaitingAchievements> = load().mapNotNull { (key, names) ->
        val appId = key.substringAfter(':').toIntOrNull() ?: return@mapNotNull null
        val owner = if (':' in key) key.substringBefore(':').toLongOrNull() ?: return@mapNotNull null else 0L
        WaitingAchievements(owner, appId, names).takeIf { owner == 0L || owner == account }
    }

    /** Steam answered for good about [sent]; what was unlocked meanwhile stays. */
    @Synchronized
    fun settle(sent: WaitingAchievements) {
        runCatching {
            val all = load().toMutableMap()
            val key = key(sent.account, sent.appId)
            val left = all[key].orEmpty() - sent.names.toSet()
            if (left.isEmpty()) all.remove(key) else all[key] = left
            save(all)
        }
    }

    private fun key(account: Long, appId: Int) = if (account == 0L) "$appId" else "$account:$appId"

    private fun load(): Map<String, List<String>> = runCatching { Json.decodeFromString<Map<String, List<String>>>(store.readText()) }.getOrDefault(emptyMap())

    private fun save(all: Map<String, List<String>>) {
        if (all.isEmpty()) store.delete() else store.writeWhole(Json.encodeToString(all))
    }
}

/**
 * Whose an unlocked achievement is, or null when it is not to be sent. One just unlocked is the signed-in account's, as the game plays with it. One left from an earlier run
 * ([leftFromEarlierRun]) is only sent when the account the game was patched for ([game]) is still the one signed in: nobody can say who played otherwise.
 */
internal fun ownerOfAchievements(signedIn: Long, game: Long, leftFromEarlierRun: Boolean): Long? = when {
    signedIn == 0L -> game
    leftFromEarlierRun && game != 0L && game != signedIn -> null
    else -> signedIn
}

/**
 * Each entry that waits for the account signed in, one by one while it stays the signed-in one: sending takes time, and the player can sign in with another account meanwhile. What is
 * left is for the next connection.
 */
internal inline fun PendingAchievements.forEachWaiting(signedIn: () -> Long, send: (WaitingAchievements) -> Unit) {
    val account = signedIn()
    for (waiting in of(account)) {
        if (signedIn() != account) return
        send(waiting)
    }
}
