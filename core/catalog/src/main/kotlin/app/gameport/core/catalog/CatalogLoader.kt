package app.gameport.core.catalog

import java.security.MessageDigest
import kotlinx.serialization.json.Json

/** A manifest that was left out, and why: the catalog never stops for one bad entry. */
data class SkippedPort(val id: String, val reason: String)

data class CatalogLoad(val ports: List<PortManifest>, val skipped: List<SkippedPort>)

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
            val bytes = readFile(entry.path)
            if (bytes == null) {
                skipped += SkippedPort(entry.id, "file ${entry.path} is missing")
                continue
            }
            if (sha256(bytes) != entry.sha256.lowercase()) {
                skipped += SkippedPort(entry.id, "the manifest does not match the fingerprint of the index")
                continue
            }
            val manifest = runCatching { json.decodeFromString(PortManifest.serializer(), bytes.decodeToString()) }
                .getOrElse {
                    skipped += SkippedPort(entry.id, "the manifest cannot be read: ${it.message}")
                    continue
                }
            if (manifest.id != entry.id) {
                skipped += SkippedPort(entry.id, "the manifest is for '${manifest.id}'")
                continue
            }
            val problems = ManifestValidator.problems(manifest)
            if (problems.isNotEmpty()) skipped += SkippedPort(entry.id, problems.joinToString("; ")) else ports += manifest
        }
        return CatalogLoad(ports, skipped)
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/** A port as this device sees it. */
data class PortEntry(val manifest: PortManifest, val compatibility: Compatibility, val installable: Boolean)

/** The ports to show on a device, the surest first, those that are not for it left out. */
fun CatalogLoad.forDevice(platformId: String?, model: String): List<PortEntry> = ports
    .map { PortEntry(it, CompatibilityRules.assess(it, platformId, model), ManifestValidator.isInstallable(it)) }
    .filter { it.compatibility != Compatibility.NOT_FOR_THIS_DEVICE }
    .sortedWith(compareBy<PortEntry> { it.compatibility.ordinal }.thenBy { it.manifest.name.lowercase() })
