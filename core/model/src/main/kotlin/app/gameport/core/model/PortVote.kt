package app.gameport.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The votes on community ports. A port has no Steam app id: it is known by the id of its catalog entry, and its votes are kept apart from those of the games, here and in the relay.

private val portJson = Json { ignoreUnknownKeys = true }

/** The answer of the player about one port, with the version of the port it is about, and whether it reached the relay (or is not to be sent). */
@Serializable
data class PortVote(val works: Boolean, val version: String? = null, val sent: Boolean = true)

/** The answers about the ports kept on this device, by id of port. */
@Serializable
data class PortVoteBook(val votes: Map<String, PortVote> = emptyMap()) {
    /** [send] is false when the player chose not to share: the answer stays on this device. */
    fun answered(port: String, works: Boolean, version: String?, send: Boolean) = copy(votes = votes + (port to PortVote(works, version, sent = !send)))

    fun unsent(): Map<String, PortVote> = votes.filterValues { !it.sent }

    /** [vote] reached the relay, or never will: unless the player answered something else meanwhile. */
    fun sent(port: String, vote: PortVote) = if (votes[port] != vote) this else copy(votes = votes + (port to vote.copy(sent = true)))

    fun toJson(): String = portJson.encodeToString(serializer(), this)

    companion object {
        fun fromJson(text: String?): PortVoteBook = text?.let { runCatching { portJson.decodeFromString(serializer(), it) }.getOrNull() } ?: PortVoteBook()
    }
}

/** What the relay takes about a port (see its README): only these fields. */
data class PortVoteMessage(
    val port: String,
    val works: Boolean,
    val version: String?,
    val appVersion: String,
    val device: String,
    val voter: String,
    val model: String = "",
    val codename: String = "",
) {
    fun toJson(): String = buildJsonObject {
        put("v", 1)
        put("port", port)
        put("verdict", if (works) Verdict.WORKS.wire else Verdict.FAILS.wire)
        put("app", appVersion)
        put("device", device)
        put("voter", voter)
        version?.trim()?.takeIf { it.isNotEmpty() }?.let { put("version", it) }
        model.trim().takeIf { it.isNotEmpty() }?.let { put("model", it) }
        codename.trim().takeIf { it.isNotEmpty() }?.let { put("codename", it) }
    }.toString()
}

/** One line of what players said of a port: a kind or model of device, an answer, a version of the port, how many, and the day of the latest. */
@Serializable
data class PortReportLine(val device: String, val verdict: String, val n: Int, val day: String = "", val model: String? = null, val name: String? = null, val version: String? = null)

/** What the relay publishes about one port. */
@Serializable
data class PortReports(val v: Int, val port: String, val works: Int = 0, val fails: Int = 0, val reports: List<PortReportLine> = emptyList()) {
    companion object {
        /** Null when the text is not an answer about [port] that this version reads. */
        fun parse(text: String?, port: String): PortReports? =
            text?.let { runCatching { portJson.decodeFromString(serializer(), it) }.getOrNull() }?.takeIf { it.v == 1 && it.port == port }
    }
}
