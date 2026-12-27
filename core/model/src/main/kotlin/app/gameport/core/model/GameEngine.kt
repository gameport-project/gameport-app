package app.gameport.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a game is made with, as its installed files say it: one of the names below, and the version when it is known. It is only made from a certain sign, never from a guess. */
@Serializable
data class GameEngine(val name: String, val version: String? = null) {
    /** The name as it is written for a person. */
    val label: String get() = LABELS[name] ?: name

    /** The engine as the relay takes it, or null for a name it does not know. A version it would not keep is left out. */
    internal fun toJson(): JsonObject? = if (name !in LABELS) null else buildJsonObject {
        put("name", name)
        version?.takeIf { VERSION.matches(it) }?.let { put("version", it) }
    }

    companion object {
        const val UNITY = "unity"
        const val UNREAL = "unreal"
        const val GODOT = "godot"

        /** A web page wrapped in an application. */
        const val WEB = "web"

        private val LABELS = mapOf(UNITY to "Unity", UNREAL to "Unreal", GODOT to "Godot", WEB to "Web")

        /** What the relay keeps as a version. */
        private val VERSION = Regex("[0-9A-Za-z.+-]{1,24}")
    }
}
