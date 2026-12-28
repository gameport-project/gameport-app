package app.gameport.core.ports

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A file attached to a release of a project, with the SHA-256 GitHub gives for it when it does. */
data class ReleaseAsset(val name: String, val url: String, val size: Long, val sha256: String?, val tag: String, val isPreRelease: Boolean = false)

@Serializable
private class ReleaseJson(
    @SerialName("tag_name") val tag: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val published: String? = null,
    val assets: List<AssetJson> = emptyList(),
)

@Serializable
private class AssetJson(
    val name: String,
    val size: Long = 0,
    @SerialName("browser_download_url") val url: String,
    val digest: String? = null,
)

/** What looking for the app of a port came to. */
sealed interface ReleaseLookup {
    data class Found(val asset: ReleaseAsset) : ReleaseLookup

    /** GitHub answered, and no release has the app. */
    data object None : ReleaseLookup

    /** GitHub gives a device without an account a number of answers an hour, and they are used up. */
    data object Limited : ReleaseLookup

    data object Offline : ReleaseLookup
}

/** Reading the answer of GitHub for the releases of a repository, and choosing the asset a manifest asks for. */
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
        return assetOf(release, pattern)
    }

    /**
     * The asset [pattern] names in the newest release that has it, from the list of the releases of a repository: a repository can hold several games, or a release
     * without the app. A full release comes first, however old, then one its author calls a pre-release.
     */
    fun selectFromList(releasesJson: String, pattern: String): ReleaseAsset? {
        val releases = runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(ReleaseJson.serializer()), releasesJson) }.getOrNull() ?: return null
        return releases.sortedByDescending { it.published.orEmpty() }.sortedBy { it.prerelease }.firstNotNullOfOrNull { assetOf(it, pattern) }
    }

    private fun assetOf(release: ReleaseJson, pattern: String): ReleaseAsset? {
        if (release.draft) return null
        val found = release.assets.filter { matches(it.name, pattern) }
        // Its name becomes the one of a file.
        val asset = found.singleOrNull()?.takeIf { '/' !in it.name && '\\' !in it.name } ?: return null
        return ReleaseAsset(
            name = asset.name,
            url = asset.url,
            size = asset.size,
            sha256 = asset.digest?.removePrefix("sha256:")?.takeIf { it.length == 64 },
            tag = release.tag,
            isPreRelease = release.prerelease,
        )
    }
}
