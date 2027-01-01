package app.gameport.core.catalog

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Text in several languages, by language code ("fr", "en"); [in] falls back to English, then to any. */
typealias Localized = Map<String, String>

fun Localized.inLanguage(language: String): String = this[language] ?: this["en"] ?: values.firstOrNull().orEmpty()

/**
 * What the catalog says about one port, read from `ports/<id>/port.json`. The manifest only chooses among actions the app knows (download an
 * APK, place files, check them): it holds no logic and runs no code. See [ManifestValidator] for what is refused.
 */
@Serializable
data class PortManifest(
    val schemaVersion: Int,
    val id: String,
    val revision: Int = 1,
    val name: String,
    val summary: Localized = emptyMap(),
    val description: Localized = emptyMap(),
    val category: String,
    val status: String = "experimental",
    val author: String = "",
    val license: String? = null,
    val links: Links = Links(),
    /** "vr" for a headset, "flat" for a phone or a tablet. */
    val formFactors: List<String>,
    val compat: List<DeviceCompat> = emptyList(),
    val media: Media = Media(),
    val apk: ApkSpec,
    val data: DataSpec? = null,
    val post: List<PostAction> = emptyList(),
    val review: Review = Review(),
)

/** The pictures of a port, carried with the catalog: a portrait [cover] (the same shape for every port), and its own [icon] and wide [hero]. */
@Serializable
data class Media(
    val cover: MediaFile? = null,
    val icon: MediaFile? = null,
    val hero: MediaFile? = null,
    val credit: Localized = emptyMap(),
    /** Captures of the port, shown from where its project keeps them. */
    val screenshots: List<Screenshot> = emptyList(),
    val videos: List<Video> = emptyList(),
)

@Serializable
data class Screenshot(val url: String, val width: Int = 0, val height: Int = 0)

/** A video of the port on another site: [url] is opened there, [thumbnail] is its picture. */
@Serializable
data class Video(val url: String, val title: String = "", val thumbnail: String = "")

@Serializable
data class MediaFile(
    val path: String,
    val sha256: String,
    val width: Int = 0,
    val height: Int = 0,
    /** Where it is shown from: the files of the app when it carries this very picture, else the place the catalog is published at. Never read from a manifest. */
    @Transient val url: String = "file:///android_asset/catalog/$path",
) {
    /** A banner rather than a square: it is shown across the top of a card. */
    val isWide: Boolean get() = height > 0 && width.toFloat() / height >= 1.5f
}

@Serializable
data class Links(val repo: String? = null, val site: String? = null, val docs: String? = null)

/**
 * Which devices the port runs on: a headset family ([family] is the id of a VR platform: "meta", "pico", "openxr"), optionally narrowed to
 * [models], with how sure that is. [level] is "announced" (the author says so) or "verified" (tried, on [verifiedOn]).
 */
@Serializable
data class DeviceCompat(
    val family: String,
    /** Model names as the device reports them ("Quest 3"), compared without case. Empty: every model of the family. */
    val models: List<String> = emptyList(),
    val level: String = "announced",
    val verifiedOn: String? = null,
    val note: Localized = emptyMap(),
)

@Serializable
data class ApkSpec(
    val source: ApkSource,
    /** A pattern on the name of the release asset, with `*` for any run of characters. */
    val assetPattern: String,
    /** Another asset for a family of devices (the build for a Pico is not the one for a Quest); [assetPattern] serves the others. */
    val variants: List<ApkVariant> = emptyList(),
    val packageName: String? = null,
    /** The SHA-256 of the signing certificate the APK must have: without it nothing is installed. */
    val signerSha256: String? = null,
)

/** The release asset for a family of devices ("meta", "pico", "openxr"). */
@Serializable
data class ApkVariant(val family: String, val assetPattern: String)

@Serializable
data class ApkSource(val type: String, val repo: String)

/** The pattern of the release asset to take on a device of the family [platformId]. */
fun ApkSpec.assetPatternFor(platformId: String?): String = variants.firstOrNull { it.family == platformId }?.assetPattern ?: assetPattern

@Serializable
data class DataSpec(
    val sources: List<DataSource> = emptyList(),
    /** Ids of sources of which at least one must be satisfied (one or the other). Empty: every required source. */
    val anyOf: List<String> = emptyList(),
    val destination: Destination? = null,
    val verify: List<VerifyFile> = emptyList(),
    val estimatedSizeBytes: Long? = null,
)

@Serializable
data class DataSource(
    val id: String,
    /** "steam" (files of a game the account owns), "user-file" or "user-folder" (something the player has). */
    val type: String,
    /** What the files come from, one of [SourcePlatform.ids]: the player sees it first of all. */
    val platform: String = SourcePlatform.PC_STEAM,
    val label: Localized = emptyMap(),
    val help: Localized = emptyMap(),
    val appId: Int? = null,
    val branch: String? = null,
    val os: String? = null,
    /** The depots of the game that hold what the port reads, when known: GamePort then does not have to look into each depot to find them. */
    val depots: List<Int> = emptyList(),
    val include: List<String> = emptyList(),
    /** Folders the port reads under another name than the game's (the first folder of a path, old name to new): Portal 2's `platform` is `portal2_platform` for the port.
     * An empty new name drops the folder: `baseq2` to nothing puts `baseq2/pak0.pak` straight in the folder of the port. */
    val rename: Map<String, String> = emptyMap(),
    /** Files, in the layout of the game, that a copy of it brought by the player must have (a file only the game has): the check of a game that cannot be compared with Steam's list. */
    val keyFiles: List<String> = emptyList(),
    val required: Boolean = true,
    val requires: List<String> = emptyList(),
    val filenamePattern: String? = null,
    val validate: Validation? = null,
)

/** Where the files of a game come from, said plainly: a computer game on Steam, a console ROM, a console dump. */
object SourcePlatform {
    const val PC_STEAM = "pc-steam"
    const val PC_OTHER = "pc-other"
    const val N64 = "n64"
    const val GAMECUBE = "gamecube"
    const val WII = "wii"
    const val SWITCH = "switch"
    const val PS3 = "ps3"
    const val PS4 = "ps4"
    const val PS5 = "ps5"
    const val PSP = "psp"
    const val N3DS = "3ds"
    const val PS1 = "ps1"
    const val PS2 = "ps2"
    const val XBOX = "xbox"
    const val XBOX_360 = "xbox360"
    const val DREAMCAST = "dreamcast"
    const val GBA = "gba"
    const val ARCADE = "arcade"

    /** The ones GamePort has a name and a color for, in the order they are listed. Another one is shown by its id: it never leaves a port out. */
    val ids = listOf(PC_STEAM, PC_OTHER, N64, GAMECUBE, WII, SWITCH, N3DS, GBA, PS1, PS2, PS3, PS4, PS5, PSP, XBOX, XBOX_360, DREAMCAST, ARCADE)
}

@Serializable
data class Validation(val sizeBytes: Long? = null, val sha1: List<String> = emptyList())

/**
 * Where the data goes, by what GamePort is able to write on a device (measured on a Quest 3):
 * - `free-folder`: the port reads a folder the player points it to; GamePort writes under Download (needs nothing).
 * - `obb-folder`: the port reads `Android/obb/<its package>` (needs nothing).
 * - `root-folder`: a fixed folder at the root of the storage (needs the access to all files).
 * - `app-picker`: the port copies the files itself, from where the player points it to.
 * - `adb-only`: the port's own folder of `Android/data`: not possible without a computer.
 */
@Serializable
data class Destination(val strategy: String, val path: String? = null)

/**
 * A file the port reads, in its folder. [demoSizeBytes]: the sizes of the demo the port writes under that name by itself, which is not the game. */
@Serializable
data class VerifyFile(val path: String, val demoSizeBytes: List<Long> = emptyList())

@Serializable
data class PostAction(val action: String, val hint: Localized = emptyMap())

@Serializable
data class Review(val status: String = "draft", val verifiedOn: String? = null, val notes: String? = null)

/** The light list the app reads first: what each port is, its revision and the fingerprint of its manifest. */
@Serializable
data class CatalogIndex(val schemaVersion: Int, val ports: List<IndexEntry>)

@Serializable
/** [sizes]: the size in bytes of the app of the port, by the asset pattern of its manifest, when the catalog knows it. */
data class IndexEntry(val id: String, val path: String, val revision: Int, val sha256: String, val sizes: Map<String, Long> = emptyMap())

/** The platforms the files of the port come from, in the order of its sources, without repeats. */
val PortManifest.sourcePlatforms: List<String> get() = data?.sources.orEmpty().map { it.platform }.distinct()
