package app.gameport.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * A short plain-text request the developer sends through the relay to one player about one game. It is only ever read and shown as text: nothing in it is opened, run,
 * or used as an address, a path or a package name.
 */
data class PlayerRequest(val id: Int, val appId: Int, val text: String, val expiresAtMs: Long) {
    fun expired(nowMs: Long): Boolean = expiresAtMs <= nowMs
}

/** Reads what the relay answers to `GET /requests`, strictly. */
object PlayerRequests {
    const val MAX_REQUESTS = 3
    const val MAX_TEXT = 240

    /** The text as it is shown: control and invisible formatting characters dropped (line breaks and tabs become spaces), cut to [MAX_TEXT] characters. */
    fun cleanText(raw: String): String {
        val kept = StringBuilder()
        for (c in raw) {
            when {
                c == '\n' || c == '\r' || c == '\t' -> kept.append(' ')
                Character.isISOControl(c) || Character.getType(c) == Character.FORMAT.toInt() -> Unit
                else -> kept.append(c)
            }
        }
        return kept.toString().trim().take(MAX_TEXT).trim()
    }

    /**
     * The requests of an answer, or null when the answer is not what the relay promises (not JSON, no `requests` list, an entry with a missing or wrong field): a bad answer is
     * rejected as a whole. Unknown fields are ignored. At most [MAX_REQUESTS] are kept, and those whose game is not in [libraryIds] (all are kept when it is null) or that have expired at [nowMs] are left out.
     */
    fun parse(text: String, libraryIds: Set<Int>?, nowMs: Long): List<PlayerRequest>? {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        val list = root["requests"] as? JsonArray ?: return null
        if (list.size > MAX_REQUESTS) return null
        val read = list.map { entry -> readOne(entry) ?: return null }
        return read.filter { (libraryIds == null || it.appId in libraryIds) && !it.expired(nowMs) }.distinctBy { it.id }
    }

    private fun readOne(entry: JsonElement): PlayerRequest? {
        val obj = entry as? JsonObject ?: return null
        val id = integer(obj["id"])?.takeIf { it > 0 } ?: return null
        val appId = integer(obj["appId"])?.takeIf { it > 0 } ?: return null
        val raw = (obj["text"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
        val text = cleanText(raw).takeIf { it.isNotEmpty() } ?: return null
        val expires = (obj["expiresAt"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return null
        return PlayerRequest(id, appId, text, expires)
    }

    private fun integer(element: JsonElement?): Int? {
        if (element == null || element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.contentOrNull?.toIntOrNull()
    }
}

/** When the relay is asked for requests: at most once every [SUCCESS_MS], and not before [RETRY_MS] after an attempt that failed. Pure, the clock is given. */
object RequestThrottle {
    const val SUCCESS_MS = 6 * 60 * 60 * 1000L
    const val RETRY_MS = 30 * 60 * 1000L

    /** [lastSuccessMs] and [lastFailureMs] are null when it never happened. A stamp in the future (the clock went back) counts as old. */
    fun due(nowMs: Long, lastSuccessMs: Long?, lastFailureMs: Long?): Boolean {
        if (lastSuccessMs != null && nowMs >= lastSuccessMs && nowMs - lastSuccessMs < SUCCESS_MS) return false
        if (lastFailureMs != null && nowMs >= lastFailureMs && nowMs - lastFailureMs < RETRY_MS) return false
        return true
    }
}

/** What the player did with the requests: the ones hidden by "Understood", and the ones declined (hidden too, and told to the relay, [undelivered] until it took the word). */
data class RequestBook(val dismissed: Set<Int> = emptySet(), val declined: Set<Int> = emptySet(), val undelivered: Set<Int> = emptySet()) {
    fun understood(id: Int) = copy(dismissed = dismissed + id)

    fun cannotTest(id: Int) = copy(declined = declined + id, undelivered = undelivered + id)

    fun declineSent(id: Int) = copy(undelivered = undelivered - id)

    /** The requests of [appId] still to show. */
    fun visible(requests: List<PlayerRequest>, appId: Int, nowMs: Long): List<PlayerRequest> =
        requests.filter { it.appId == appId && !it.expired(nowMs) && it.id !in dismissed && it.id !in declined }

    /** What is kept of the book: the ids of requests that are gone from the list are forgotten, except a decline the relay has not heard yet. */
    fun pruned(current: Set<Int>) = RequestBook(dismissed.filter { it in current }.toSet(), declined.filter { it in current || it in undelivered }.toSet(), undelivered)
}
