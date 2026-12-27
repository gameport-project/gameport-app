package app.gameport.core.catalog

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The catalog the app carries must be sound: every manifest read, valid, and matching the fingerprint of the index. */
class BundledCatalogTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "core/catalog/src/main/assets/catalog") }
        .first { it.isDirectory }

    private fun load() = CatalogLoader.load(File(root, "index.json").readText()) { path -> File(root, path).takeIf { it.isFile }?.readBytes() }

    @Test
    fun `every port of the index is read and valid`() {
        val result = load()
        assertEquals("left out: ${result.skipped}", emptyList<SkippedPort>(), result.skipped)
        assertTrue(result.ports.size >= 4)
    }

    @Test
    fun `every manifest on disk is in the index`() {
        val onDisk = File(root, "ports").listFiles { f -> f.isDirectory }.orEmpty().map { it.name }.toSet()
        assertEquals(onDisk, load().ports.map { it.id }.toSet())
    }

    @Test
    fun `a port is installable only when it is reviewed and has what checks its APK`() {
        load().ports.forEach { port ->
            val complete = port.review.status == "reviewed" && !port.apk.packageName.isNullOrBlank() && !port.apk.signerSha256.isNullOrBlank()
            assertEquals(port.id, complete, ManifestValidator.isInstallable(port))
        }
    }

    @Test
    fun `every installable port has an APK pattern for the families it is announced for`() {
        load().ports.filter(ManifestValidator::isInstallable).forEach { port ->
            port.compat.map { it.family }.forEach { family -> assertTrue("${port.id} $family", port.apk.assetPatternFor(family).isNotBlank()) }
        }
    }

    @Test
    fun `a manifest changed without rebuilding the index is refused`() {
        val index = File(root, "index.json").readText()
        val result = CatalogLoader.load(index) { path -> File(root, path).readBytes() + "x".toByteArray() }
        assertTrue(result.ports.isEmpty())
        assertTrue(result.skipped.all { "fingerprint" in it.reason })
    }

    @Test
    fun `an index that cannot be read leaves an empty catalog and says why`() {
        val result = CatalogLoader.load("not json") { null }
        assertTrue(result.ports.isEmpty())
        assertEquals(1, result.skipped.size)
    }

    @Test
    fun `every picture of a manifest is there and is the one the manifest fingerprints`() {
        load().ports.forEach { port ->
            listOfNotNull(port.media.cover, port.media.icon, port.media.hero).forEach { file ->
                val bytes = File(root, file.path).takeIf { it.isFile }?.readBytes()
                assertTrue("${port.id}: ${file.path} is missing", bytes != null)
                assertEquals("${port.id}: ${file.path}", file.sha256, CatalogLoader.sha256(bytes!!))
                assertTrue("a picture stays light: ${file.path}", bytes.size < 400_000)
            }
        }
    }

    @Test
    fun `every port has a portrait cover, the same shape for all`() {
        load().ports.forEach { port ->
            val cover = port.media.cover
            assertTrue(port.id, cover != null && cover.width == 600 && cover.height == 900)
        }
    }

    @Test
    fun `no text of the catalog has a semicolon`() {
        load().ports.forEach { port ->
            (port.summary.values + port.description.values + port.media.credit.values).forEach { assertTrue("${port.id}: $it", ';' !in it) }
        }
    }

    @Test
    fun `the demos the ports of Quake write do not pass for the games`() {
        val ports = load().ports.associateBy { it.id }
        assertTrue("id1/pak1.pak" in ports.getValue("quakequest").data!!.verify.map { it.path })
        val quake2 = ports.getValue("quake2quest").data!!
        assertEquals(mapOf("baseq2" to ""), quake2.sources.first { it.id == "steam" }.rename)
        assertEquals(listOf(VerifyFile("pak0.pak", listOf(49_951_322L))), quake2.verify)
    }

    @Test
    fun `Half-Life does not ask for its content with less violence`() {
        val source = load().ports.first { it.id == "lambda1vr" }.data!!.sources.single()
        assertEquals("6 is that content (see AppDepotsTest)", listOf(1), source.depots)
    }

    @Test
    fun `Episode Two asks for the folder of Episode One`() {
        val sources = load().ports.first { it.id == "sourcevr" }.data!!.sources.associateBy { it.id }
        assertEquals(listOf("episodic/gameinfo.txt", "ep2/gameinfo.txt"), sources.getValue("ep2").keyFiles)
        assertTrue("ep2" in sources.getValue("ez").requires)
    }

    @Test
    fun `the versions said to be corrected are of ports the app carries, and are not the ones it carries`() {
        val index = CatalogLoader.index(File(root, "index.json").readText())!!.ports.associate { it.id to it.sha256 }
        val replaced = kotlinx.serialization.json.Json.decodeFromString<Map<String, List<String>>>(File(root, "replaced.json").readText())
        replaced.forEach { (id, versions) ->
            assertTrue(id, id in index && versions.isNotEmpty() && versions.all(ManifestValidator.SHA256::matches))
            assertTrue("$id: the catalog has the correction, the entry is to be removed", index[id] !in versions)
        }
    }
}
