package app.gameport.core.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How the last save sync of a game went. [PENDING]: something may be left to send, because the saves on this device differ from the cloud's or because a look at Steam Cloud has
 * begun and not come to its end. [WAITING]: only the next start of the game can settle it (both sides changed and the player chooses, or a download is due), so nothing is tried before.
 */
enum class SyncStatus { OK, OFFLINE, FAILED, PENDING, WAITING }

/** Remembers, per Steam app, the outcome of the last save sync so the game's page can report a problem. */
@Singleton
class SyncStatusStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("gameport_sync_status", Context.MODE_PRIVATE)
    private val _statuses = MutableStateFlow(read())

    val statuses: StateFlow<Map<Int, SyncStatus>> = _statuses.asStateFlow()

    fun record(appId: Int, status: SyncStatus) {
        if (_statuses.value[appId] == status) return
        // Written before anything goes on: GamePort can be stopped the next moment, and what is left to send must be known when it comes back.
        prefs.edit().putString(appId.toString(), status.name).commit()
        _statuses.value = _statuses.value + (appId to status)
    }

    /** Before this was kept, a sync was said to be done as soon as it began: true until the games were looked over once for the ones it left behind (see [lookedOver]). */
    val toLookOver: Boolean get() = !prefs.getBoolean(LOOKED_OVER, false)

    fun lookedOver() {
        prefs.edit().putBoolean(LOOKED_OVER, true).commit()
    }

    fun clear() {
        prefs.edit().clear().apply()
        _statuses.value = emptyMap()
    }

    private fun read(): Map<Int, SyncStatus> = prefs.all.mapNotNull { (key, value) ->
        val appId = key.toIntOrNull() ?: return@mapNotNull null
        val status = runCatching { SyncStatus.valueOf(value.toString()) }.getOrNull() ?: return@mapNotNull null
        appId to status
    }.toMap()

    private companion object {
        const val LOOKED_OVER = "looked_over"
    }
}
