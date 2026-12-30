package app.gameport.core.settings

import android.content.Context
import app.gameport.core.model.GameDefaultsList
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * What the developer tells the app about the games from the relay's console (see [GameDefaultsList]). The last list read is kept on this device and asked again when it is old:
 * when GamePort opens, when the page of a game opens and when a game is about to be patched. Until one was read (the very first start without a network) the list is empty,
 * and a list that cannot be read never replaces the one in use.
 */
@Singleton
class GameDefaults @Inject constructor(@ApplicationContext private val context: Context) {
    private val debuggable = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val kept = File(context.noBackupFilesDir, "game-defaults-relay.json")
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal var fetch: suspend () -> String? = { download(if (debuggable) "$RELAY/test/game-defaults" else "$RELAY/game-defaults") }
    internal var now: () -> Long = System::currentTimeMillis

    /** When GamePort was last installed or updated: a copy from before is asked again, as the new version may read what the old one did not. */
    internal var updatedAt: () -> Long = { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L) }

    private val _list = MutableStateFlow(runCatching { kept.readText() }.getOrNull()?.let(GameDefaultsList::fromRelay) ?: GameDefaultsList())

    /** The list in use, and what it becomes when the relay says otherwise. */
    val lists: StateFlow<GameDefaultsList> = _list.asStateFlow()

    /** The list in use now. */
    val list: GameDefaultsList get() = _list.value

    /** Reads the list, without waiting for it, if what is kept is old. */
    fun start(maxAgeMs: Long? = null) {
        scope.launch { if (maxAgeMs == null) refreshIfStale() else refreshIfStale(maxAgeMs) }
    }

    /** Asks the relay again when what is kept is older than [maxAgeMs] (or was never read). Safe to call whenever; one reading at a time. */
    suspend fun refreshIfStale(maxAgeMs: Long = if (debuggable) app.gameport.core.model.RelayRefresh.DEBUG_MS else app.gameport.core.model.RelayRefresh.GAME_DEFAULTS_MS) {
        lock.withLock {
            if (!app.gameport.core.model.RelayRefresh.due(if (kept.exists() && kept.lastModified() >= updatedAt()) now() - kept.lastModified() else null, maxAgeMs)) return
            val text = fetch() ?: return
            val read = GameDefaultsList.fromRelay(text) ?: return
            runCatching { kept.writeText(text) }
            _list.value = read
        }
    }

    private suspend fun download(address: String): String? = withContext(Dispatchers.IO) {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode == HttpURLConnection.HTTP_OK) connection.inputStream.bufferedReader().use { it.readText() } else null
        } catch (e: java.io.IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** A game about to be patched asks for a list no older than this, so what was just added in the console is used. */
        const val FOR_A_PATCH_MS = 10 * 60 * 1000L

        private const val RELAY = "https://gameport-relay.gameport.workers.dev"
        private const val TIMEOUT_MS = 10_000
    }
}
