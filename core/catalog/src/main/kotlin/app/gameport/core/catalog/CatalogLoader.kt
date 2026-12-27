package app.gameport.core.catalog

import java.security.MessageDigest
import kotlinx.serialization.json.Json

/** A manifest that was left out, and why: the catalog never stops for one bad entry. */
data class SkippedPort(val id: String, val reason: String)

/** [withdrawn]: the ports the catalog no longer lists. They are not offered, and stay known for the players who have them. */
data class CatalogLoad(val ports: List<PortManifest>, val skipped: List<SkippedPort>, val withdrawn: List<PortManifest> = emptyList()) {
    /** Every port known, for what is on the device already. */
    val all: List<PortManifest> get() = ports + withdrawn
}

/**
 * Reads a catalog: the index, then each manifest it lists. A manifest whose fingerprint is not the index's, that cannot be read, or that the
 * [ManifestValidator] refuses is left out and reported, and the others are kept. Pure, so it is the same for the files the app carries and for
 * what will later be fetched.
 */
object CatalogLoader {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(indexText: String, readFile: (String) -> ByteArray?): CatalogLoad {
        val index = runCatching { json.decodeFromString(CatalogIndex.serializer(), indexText) }
            .getOrElse { return CatalogLoad(emptyList(), listOf(SkippedPort("*", "the index cannot be read: ${it.message}"))) }
        if (index.schemaVersion != ManifestValidator.SUPPORTED_SCHEMA) {
            return CatalogLoad(emptyList(), listOf(SkippedPort("*", "index schema ${index.schemaVersion} is not supported")))
        }
        val ports = mutableListOf<PortManifest>()
        val skipped = mutableListOf<SkippedPort>()
        for (entry in index.ports) {
            when (val read = read(entry, readFile(entry.path))) {
                is Read.Port -> ports += read.manifest
                is Read.Refused -> skipped += SkippedPort(entry.id, read.reason)
            }
        }
        return CatalogLoad(ports, skipped)
    }

    internal sealed interface Read {
        data class Port(val manifest: PortManifest) : Read
        data class Refused(val reason: String) : Read
    }

    /** One manifest of the catalog, checked in full: whichever way it came, it is trusted no further than this. */
    internal fun read(entry: IndexEntry, bytes: ByteArray?): Read {
        if (bytes == null) return Read.Refused("file ${entry.path} is missing")
        if (bytes.size > MAX_MANIFEST_BYTES) return Read.Refused("the manifest is too large (${bytes.size} bytes)")
        if (sha256(bytes) != entry.sha256.lowercase()) return Read.Refused("the manifest does not match the fingerprint of the index")
        val manifest = runCatching { json.decodeFromString(PortManifest.serializer(), bytes.decodeToString()) }
            .getOrElse { return Read.Refused("the manifest cannot be read: ${it.message}") }
        if (manifest.id != entry.id) return Read.Refused("the manifest is for '${manifest.id}'")
        val problems = runCatching { ManifestValidator.problems(manifest) }.getOrElse { listOf("the manifest cannot be checked: ${it.message}") }
        return if (problems.isEmpty()) Read.Port(manifest) else Read.Refused(problems.joinToString("; "))
    }

    /** The index in [text], or null when it is not one this app can use. */
    internal fun index(text: String): CatalogIndex? =
        text.takeIf { it.length <= MAX_INDEX_BYTES }?.let { runCatching { json.decodeFromString(CatalogIndex.serializer(), it) }.getOrNull() }
            ?.takeIf { it.schemaVersion == ManifestValidator.SUPPORTED_SCHEMA && it.ports.size <= MAX_PORTS }

    /** Far above what is published (a manifest takes some 7 KB, the index some 10): beyond that it is not a catalog. */
    internal const val MAX_MANIFEST_BYTES = 128 * 1024
    internal const val MAX_INDEX_BYTES = 512 * 1024
    internal const val MAX_PORTS = 1_000

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/** A port as this device sees it. */
data class PortEntry(
    val manifest: PortManifest,
    val compatibility: Compatibility,
    val installable: Boolean,
    /** The catalog no longer lists it: only for what is on the device already. */
    val withdrawn: Boolean = false,
)

/** The ports to show on a device, the surest first, those that are not for it left out. */
fun CatalogLoad.forDevice(platformId: String?, model: String): List<PortEntry> = ports
    .map { PortEntry(it, CompatibilityRules.assess(it, platformId, model), ManifestValidator.isInstallable(it)) }
    .filter { it.compatibility != Compatibility.NOT_FOR_THIS_DEVICE }
    .sortedWith(compareBy<PortEntry> { it.compatibility.ordinal }.thenBy { it.manifest.name.lowercase() })

/** One port as this device sees it, whether or not it is still listed: the page of a port the player has. */
fun CatalogLoad.entryOf(id: String, platformId: String?, model: String): PortEntry? =
    CatalogLoad(ports.filter { it.id == id }, emptyList()).forDevice(platformId, model).firstOrNull()
        ?: withdrawn.firstOrNull { it.id == id }?.let { PortEntry(it, CompatibilityRules.assess(it, platformId, model), installable = false, withdrawn = true) }
