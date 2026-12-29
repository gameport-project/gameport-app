package app.gameport.core.sync

import android.content.Context
import android.util.Log
import app.gameport.core.install.GameEventLog
import app.gameport.core.install.InstalledGames
import app.gameport.core.model.SteamConnection
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.AchievementUpload
import app.gameport.core.steam.AchievementUploader
import app.gameport.core.steam.AchievementsRepository
import app.gameport.core.steam.EarnedRecord
import app.gameport.core.steam.SteamAuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Adds the achievements a game unlocked to the Steam account, when the player turned that on. The game's hook says what the shim
 * recorded; the names wait here, in a file, until Steam took them, so an achievement unlocked offline, or while GamePort was
 * stopped, is not lost. What Steam refuses is dropped after being noted in the game's events, since asking again would give the
 * same answer. Nothing is queued while the option is off, and nothing is sent for what was unlocked before it was turned on.
 */
@Singleton
class SteamAchievementSync @Inject constructor(
    @ApplicationContext context: Context,
    private val installed: InstalledGames,
    private val settings: UserSettings,
    private val uploader: AchievementUploader,
    private val auth: SteamAuthRepository,
    private val achievements: AchievementsRepository,
    private val events: GameEventLog,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = PendingAchievements(File(context.filesDir, "pending-steam-achievements.json"))
    private val sending = Mutex()

    /** Sends what waits when GamePort starts (the sending signs in by itself), and again each time the connection comes back. */
    fun start() {
        scope.launch {
            auth.connection.collect { connection -> if (connection == SteamConnection.ONLINE) flush() }
        }
    }

    /**
     * [names] are the achievements [packageName] just unlocked (the names the game uses), or unlocked in an earlier run without GamePort hearing of it ([leftFromEarlierRun]). [gameAccount] is the
     * account the game was patched for, 0 when its hook does not say. They are written down before this returns, then sent aside. False when they could not be: the game says them again.
     */
    fun unlocked(packageName: String, names: List<String>, gameAccount: Long = 0L, leftFromEarlierRun: Boolean = false): Boolean {
        if (names.isEmpty() || !settings.sendAchievementsToSteam.value) return true
        val appId = installed.all().entries.firstOrNull { it.value == packageName }?.key ?: return true
        val owner = ownerOfAchievements(auth.knownAccount, gameAccount, leftFromEarlierRun)
        if (owner == null) {
            events.note(appId, "${names.size} achievement(s) left from an earlier run are not sent: another account is signed in")
            return true
        }
        if (!pending.add(owner, appId, names)) return false
        scope.launch { flush() }
        return true
    }

    /**
     * A game is starting: [current] is the record of its unlocked achievements as it has it. Returns that record with what the Steam account
     * has added (earned on another device, for example), or null when nothing is to be added or Steam cannot be asked in time. Nothing is
     * ever taken out of the record. Follows the same option as the sending.
     */
    suspend fun mergedRecord(packageName: String, current: String): String? {
        if (!settings.sendAchievementsToSteam.value) return null
        val appId = installed.all().entries.firstOrNull { it.value == packageName }?.key ?: return null
        val list = achievements.forSync(appId, PULL_TIMEOUT_MS) ?: return null
        val merged = EarnedRecord.merge(current, list.items)
        if (merged != null) events.note(appId, "achievements of the Steam account given to the game at start: ${list.items.count { it.unlocked }} unlocked on Steam")
        return merged
    }

    private suspend fun flush() = sending.withLock {
        if (!settings.sendAchievementsToSteam.value) return@withLock
        pending.forEachWaiting({ auth.knownAccount }) { waiting ->
            val (_, appId, names) = waiting
            val outcome = runCatching { uploader.upload(appId, names) }.getOrElse {
                events.failure(appId, "adding achievements to Steam", it)
                return@forEachWaiting
            }
            when (outcome) {
                is AchievementUpload.Sent -> { events.note(appId, "added to Steam: ${outcome.names.joinToString()}"); pending.settle(waiting) }
                is AchievementUpload.NothingToSend -> {
                    events.note(appId, "nothing to add to Steam (already there: ${outcome.already.size}, unknown to the game: ${outcome.unknown.joinToString()})")
                    pending.settle(waiting)
                }
                is AchievementUpload.Refused -> { events.note(appId, "Steam refused the achievements ${names.joinToString()}: ${outcome.reason}"); pending.settle(waiting) }
                is AchievementUpload.Planned, AchievementUpload.Offline -> Log.i(TAG, "app $appId: waiting for Steam")
            }
        }
    }

    private companion object {
        const val TAG = "GPAchievements"

        /** The game waits for this at its start, so Steam is given little time. */
        const val PULL_TIMEOUT_MS = 3_000L
    }
}
