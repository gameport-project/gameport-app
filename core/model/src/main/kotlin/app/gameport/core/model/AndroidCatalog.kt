package app.gameport.core.model

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What is gone of an app the catalog marks: its store page, its Android build, or both. [UNKNOWN] is a catalog that does not say (it is older than the reason, or newer than this version). */
enum class Withdrawal(val id: String) {
    /** The store page is gone and the Android build is still on Steam: an account that has the game can still install it. */
    STORE("store"),
    ANDROID("android"),
    BOTH("both"),
    UNKNOWN(""),
    ;

    companion object {
        fun of(id: String?): Withdrawal = entries.firstOrNull { it.id == id } ?: UNKNOWN
    }
}

/**
 * A Steam app that has an Android build, as the catalog repository publishes it (see its README). Every field but the ids has a default, so a file
 * from a later version that drops or adds one is still read.
 */
@Serializable
data class AndroidApp(
    val appid: Int,
    val name: String,
    /** `game`, `demo` or `beta`. */
    val type: String = "game",
    val parent: Int? = null,
    val vr: Boolean = false,
    /** `only`, `supported` or `none`. */
    val vrMode: String = "none",
    /** `ready`: a build is published; `unreleased`: an Android depot exists but nothing can be installed yet. */
    val android: String = "unreleased",
    val installable: Boolean = false,
    /** The day the catalog marked the app, because its store page or its Android build is gone (it is then not installable), or null while both are there. */
    val delisted: String? = null,
    /** Why it is marked (see [Withdrawal]); null when the catalog does not say. */
    val delistedReason: String? = null,
    /** The day the catalog first saw the build installable, or null when that was before it kept track. */
    val androidSince: String? = null,
    val runtime: String? = null,
    val frame: String? = null,
    val deck: String? = null,
    val release: String? = null,
    val developer: List<String> = emptyList(),
    val publisher: List<String> = emptyList(),
    val reviewPercent: Int? = null,
    val reviewCount: Int? = null,
    val metacritic: Int? = null,
    val modes: List<String> = emptyList(),
    val controller: String? = null,
    val languages: List<String> = emptyList(),
    val audio: List<String> = emptyList(),
    val subtitles: List<String> = emptyList(),
    val platforms: List<String> = emptyList(),
    val tags: List<Int> = emptyList(),
    /** The catalog says Steam files it as sexual content, from all its tags and its content descriptors (a demo that has no tags included). Absent means no. */
    val adult: Boolean = false,
    val store: String? = null,
    val cover: String? = null,
    val banner: String? = null,
    val header: String? = null,
    val capsule: String? = null,
    val installBytes: Long = 0,
    val downloadBytes: Long = 0,
) {
    /**
     * The picture to show for this entry: the slots in [order] first, then the ones left, then Steam's standard names for the number, so that an
     * entry with no picture of its own still has something to try (see [Art]).
     */
    fun art(vararg order: ArtSlot): Art {
        val slots = mapOf(ArtSlot.COVER to cover, ArtSlot.BANNER to banner, ArtSlot.HEADER to header, ArtSlot.CAPSULE to capsule)
        val chosen = (order.toList() + ArtSlot.entries).distinct().mapNotNull { slots[it] }
        return Art.of(chosen + Covers.capsule(appid).candidates)
    }

    /** What is gone of the app, or null when it is not marked. */
    val withdrawal: Withdrawal? get() = if (delisted != null) Withdrawal.of(delistedReason) else null

    /** Its Android version is announced and not published yet: not a game that had one, or a store page, and lost it. */
    val isComing: Boolean get() = !installable && delisted == null

    /** The day [androidSince] names, when it is a date. */
    val arrival: LocalDate? get() = androidSince?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** The catalog marks it adult, or one of the tags that tell it holds nudity or sexual content is among the ones it keeps (an older file has no mark). */
    val isAdult: Boolean get() = adult || tags.any { it in ADULT_TAGS }

    companion object {
        /** The store tags of adult content: Nudity, Sexual Content, NSFW and Hentai. */
        val ADULT_TAGS = setOf(6650, 12095, 24904, 9130)
    }
}

@Serializable
data class AndroidCatalog(
    val v: Int = 1,
    val count: Int = 0,
    val apps: List<AndroidApp> = emptyList(),
) {
    fun of(appId: Int): AndroidApp? = apps.firstOrNull { it.appid == appId }

    /**
     * The apps whose Android build arrived in the last [days] days up to [today], the newest first. The window slides with the day: what a date
     * of arrival tells is when the catalog first saw a published build, not when the game came out.
     */
    fun arrivals(today: LocalDate, days: Long = 14, vr: Boolean? = null): List<AndroidApp> {
        val from = today.minusDays(days)
        return apps
            .filter { it.installable && (vr == null || it.vr == vr) }
            .filter { app -> app.arrival?.let { !it.isBefore(from) && !it.isAfter(today) } == true }
            .sortedWith(compareByDescending<AndroidApp> { it.arrival }.thenBy { it.name.lowercase() })
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The file, or null when it cannot be read or is not a catalog this version understands. */
        fun parse(text: String?): AndroidCatalog? =
            runCatching { json.decodeFromString(serializer(), text.orEmpty()) }.getOrNull()?.takeIf { it.v == 1 && it.apps.isNotEmpty() }
    }
}
