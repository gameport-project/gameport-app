package app.gameport.core.sync

import android.content.Context
import app.gameport.core.install.InstalledGames
import app.gameport.core.model.PlayerRequest
import app.gameport.core.model.PlayerRequests
import app.gameport.core.model.RequestBook
import app.gameport.core.model.RequestThrottle
import app.gameport.core.settings.GameVerdicts
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineExceptionHandler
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

/** A scope for work nobody waits for: whatever it throws is told to [onFailure] and never closes GamePort. */
internal fun backgroundScope(onFailure: (Throwable) -> Unit): CoroutineScope =
    CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error -> onFailure(error) })

/** How the relay is asked for requests and told that one cannot be done. */
internal interface RequestsTransport {
    /** The body of the answer, or null when it could not be had (no connection, not a 200, too big). */
    suspend fun fetch(voter: String): String?

    /** True when the relay took the word. */
    suspend fun decline(voter: String, id: Int): Boolean
}

internal class HttpRequestsTransport(private val base: String = RELAY) : RequestsTransport {
    override suspend fun fetch(voter: String): String? = withContext(Dispatchers.IO) {
        val connection = URL("$base/requests?voter=${urlEncode(voter)}").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            // A small answer is expected: what is bigger is not read.
            val bytes = connection.inputStream.use { it.readUpTo(MAX_BYTES + 1) }
            if (bytes.size > MAX_BYTES) null else String(bytes, Charsets.UTF_8)
        } catch (e: java.io.IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun decline(voter: String, id: Int): Boolean = withContext(Dispatchers.IO) {
        val connection = URL("$base/requests/decline?voter=${urlEncode(voter)}&id=$id").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.responseCode == HttpURLConnection.HTTP_NO_CONTENT
        } catch (e: java.io.IOException) {
            false
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val RELAY = "https://gameport-relay.gameport.workers.dev"
        const val TIMEOUT_MS = 10_000
        const val MAX_BYTES = 16 * 1024
    }
}

/**
 * The short requests the developer sends to this player about a game, through the relay. They are asked for at most once every six hours (a failed try is repeated after half an
 * hour at the earliest), when GamePort comes to the screen or a game page opens, and only when the player shares data with the relay and has a game installed. What comes back
 * is only read and shown as text on the page of the game; the player's next answer or report about that game is how the relay knows the request was seen.
 */
@Singleton
class PlayerRequestsRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val verdicts: GameVerdicts,
    private val installed: InstalledGames,
) {
    private val prefs = context.getSharedPreferences("gameport_player_requests", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val scope = backgroundScope { android.util.Log.w("PlayerRequests", "the requests could not be asked for", it) }
    internal var transport: RequestsTransport = HttpRequestsTransport()
    internal var now: () -> Long = System::currentTimeMillis

    private val _requests = MutableStateFlow(readKept())
    private val _book = MutableStateFlow(readBook())

    /** The requests kept from the last answer (those expired or hidden are filtered where they are shown, see [RequestBook.visible]). */
    val requests: StateFlow<List<PlayerRequest>> = _requests.asStateFlow()

    /** What the player did with them. */
    val book: StateFlow<RequestBook> = _book.asStateFlow()

    /** The requests still to show on the page of [appId], now. */
    fun visibleFor(appId: Int): List<PlayerRequest> = _book.value.visible(_requests.value, appId, now())

    /** Asks the relay when it is time (see [RequestThrottle]). Safe to call whenever GamePort or a game page comes to the screen: it returns at once when it is not time. */
    fun checkIfDue() {
        scope.launch { check() }
    }

    internal suspend fun check() {
        lock.withLock {
            // Nothing is sent when the player does not share with the relay, or has no game.
            if (!verdicts.share.value) return
            val library = installed.all().keys
            if (library.isEmpty()) return
            val time = now()
            if (!RequestThrottle.due(time, stamp(SUCCESS), stamp(FAILURE))) return
            val voter = verdicts.voterId
            // A decline the relay has not heard yet goes first.
            for (id in _book.value.undelivered.toList()) {
                if (transport.decline(voter, id)) save(_book.value.declineSent(id))
            }
            val answer = transport.fetch(voter)
            val read = answer?.let { PlayerRequests.parse(it, library, time) }
            if (read == null) {
                prefs.edit().putLong(FAILURE, time).apply()
                return
            }
            prefs.edit().putLong(SUCCESS, time).remove(FAILURE).putString(KEPT, encode(read)).apply()
            _requests.value = read
            save(_book.value.pruned(read.map { it.id }.toSet()))
        }
    }

    /** The player pressed "Understood": the request is hidden here, nothing is sent. */
    fun understood(id: Int) = save(_book.value.understood(id))

    /** The player cannot test: the request is hidden at once and the relay is told (again at the next check if it cannot be reached). */
    fun cannotTest(id: Int) {
        save(_book.value.cannotTest(id))
        scope.launch {
            lock.withLock {
                if (id in _book.value.undelivered && transport.decline(verdicts.voterId, id)) save(_book.value.declineSent(id))
            }
        }
    }

    private fun save(book: RequestBook) {
        prefs.edit().putString(DISMISSED, join(book.dismissed)).putString(DECLINED, join(book.declined)).putString(UNDELIVERED, join(book.undelivered)).apply()
        _book.value = book
    }

    private fun stamp(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null

    private fun readBook() = RequestBook(ids(DISMISSED), ids(DECLINED), ids(UNDELIVERED))

    private fun ids(key: String): Set<Int> = prefs.getString(key, "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet()

    private fun join(ids: Set<Int>) = ids.joinToString(",")

    /** The kept list is read back with the same strict reading, without the library filter (it was applied when kept) and without dropping the expired. */
    private fun readKept(): List<PlayerRequest> = prefs.getString(KEPT, null)?.let { text ->
        runCatching { PlayerRequests.parse(text, null, Long.MIN_VALUE) }.getOrNull()
    }.orEmpty()

    private fun encode(list: List<PlayerRequest>): String {
        val array = kotlinx.serialization.json.buildJsonArray {
            list.forEach { r ->
                add(kotlinx.serialization.json.buildJsonObject {
                    put("id", kotlinx.serialization.json.JsonPrimitive(r.id))
                    put("appId", kotlinx.serialization.json.JsonPrimitive(r.appId))
                    put("text", kotlinx.serialization.json.JsonPrimitive(r.text))
                    put("expiresAt", kotlinx.serialization.json.JsonPrimitive(java.time.Instant.ofEpochMilli(r.expiresAtMs).toString()))
                })
            }
        }
        return kotlinx.serialization.json.buildJsonObject { put("requests", array) }.toString()
    }

    private companion object {
        const val SUCCESS = "lastSuccess"
        const val FAILURE = "lastFailure"
        const val KEPT = "kept"
        const val DISMISSED = "dismissed"
        const val DECLINED = "declined"
        const val UNDELIVERED = "undelivered"
    }
}
