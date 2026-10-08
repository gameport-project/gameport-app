package app.gameport.core.ports

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A file attached to a release of a project, with the SHA-256 GitHub gives for it when it does. */
data class ReleaseAsset(val name: String, val url: String, val size: Long, val sha256: String?, val tag: String)

@Serializable
private class ReleaseJson(
    @SerialName("tag_name") val tag: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<AssetJson> = emptyList(),
)

@Serializable
private class AssetJson(
    val name: String,
    val size: Long = 0,
    @SerialName("browser_download_url") val url: String,
    val digest: String? = null,
)

/** Reading the answer of GitHub for the latest release of a repository, and choosing the asset a manifest asks for. */
object ReleaseAssets {
    private val json = Json { ignoreUnknownKeys = true }

    /** A file name pattern with `*` for any run of characters, matched on the whole name without regard to case. */
    fun matches(name: String, pattern: String): Boolean {
        val regex = pattern.split('*').joinToString(".*") { Regex.escape(it) }
        return Regex("^$regex$", RegexOption.IGNORE_CASE).matches(name)
    }

    /** The asset of the release that [pattern] names, or null when there is none or more than one (it would be a guess). */
    fun select(releaseJson: String, pattern: String): ReleaseAsset? {
        val release = runCatching { json.decodeFromString(ReleaseJson.serializer(), releaseJson) }.getOrNull() ?: return null
        if (release.draft) return null
        val found = release.assets.filter { matches(it.name, pattern) }
        val asset = found.singleOrNull() ?: return null
        return ReleaseAsset(
            name = asset.name,
            url = asset.url,
            size = asset.size,
            sha256 = asset.digest?.removePrefix("sha256:")?.takeIf { it.length == 64 },
            tag = release.tag,
        )
    }
}
