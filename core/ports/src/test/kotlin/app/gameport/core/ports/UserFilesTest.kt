package app.gameport.core.ports

import app.gameport.core.catalog.ApkSource
import app.gameport.core.catalog.ApkSpec
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.DataSpec
import app.gameport.core.catalog.DeviceCompat
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.VerifyFile
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserFilesTest {
    @get:Rule val temp = TemporaryFolder()

    private fun port(data: DataSpec?) = PortManifest(
        schemaVersion = 1, id = "p", name = "P", category = "source-port", formFactors = listOf("vr"), compat = listOf(DeviceCompat("meta")),
        apk = ApkSpec(ApkSource("github-release", "o/r"), "*.apk"), data = data,
    )

    private fun missing(data: DataSpec?, present: Set<String> = emptySet(), folder: File? = temp.root, readable: Boolean = true) =
        UserFiles.missing(port(data), present, folder, readable).associate { it.source.id to it.state }

    private val rom = DataSource("rom", "user-file", required = true, filenamePattern = "(?i).*\\.z64$")

    @Test
    fun `a port that needs nothing of the player lacks nothing`() {
        assertEquals(emptyMap<String, Provided>(), missing(null))
        assertEquals(emptyMap<String, Provided>(), missing(DataSpec(sources = listOf(DataSource("s", "steam", appId = 1, required = true)))))
        assertEquals("not required", emptyMap<String, Provided>(), missing(DataSpec(sources = listOf(rom.copy(required = false)))))
    }

    @Test
    fun `a file is missing until it is there, by its name`() {
        val data = DataSpec(sources = listOf(rom))
        assertEquals(mapOf("rom" to Provided.MISSING), missing(data))
        File(temp.root, "readme.txt").writeText("x")
        assertEquals(mapOf("rom" to Provided.MISSING), missing(data))
        File(temp.root, "roms").mkdirs()
        File(temp.root, "roms/Game.Z64").writeText("x")
        assertEquals(emptyMap<String, Provided>(), missing(data))
    }

    @Test
    fun `what GamePort cannot look at is not said to be missing`() {
        val data = DataSpec(sources = listOf(rom))
        assertEquals("chosen in the port", mapOf("rom" to Provided.UNKNOWN), missing(data, folder = null))
        assertEquals("no access to all files", mapOf("rom" to Provided.UNKNOWN), missing(data, readable = false))
        assertEquals("nothing tells it", mapOf("rom" to Provided.UNKNOWN), missing(DataSpec(sources = listOf(rom.copy(filenamePattern = null)))))
    }

    @Test
    fun `one of several is enough, a game of Steam or the player's files`() {
        val data = DataSpec(
            sources = listOf(DataSource("steam", "steam", appId = 1), DataSource("own", "user-folder", filenamePattern = "pak0")),
            anyOf = listOf("steam", "own"), verify = listOf(VerifyFile("pak0.pak", listOf(4L))),
        )
        assertEquals(mapOf("own" to Provided.MISSING), missing(data))
        assertEquals(emptyMap<String, Provided>(), missing(data, present = setOf("steam")))
        File(temp.root, "pak0.pak").writeText("demo")
        assertEquals("the demo is not the game", mapOf("own" to Provided.MISSING), missing(data))
        File(temp.root, "pak0.pak").writeText("the game")
        assertEquals(emptyMap<String, Provided>(), missing(data))
    }

    /** SourceVR as the app carries it. */
    private val sourceVr = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "core/catalog/src/main/assets/catalog") }.first { it.isDirectory }.let { root ->
        app.gameport.core.catalog.CatalogLoader.load(File(root, "index.json").readText()) { File(root, it).readBytes() }.ports.first { it.id == "sourcevr" }.data!!
    }

    private fun lacking(id: String, taken: Set<String>) = UserFiles.lacking(sourceVr, sourceVr.sources.first { it.id == id }, temp.root, taken)

    @Test
    fun `Entropy Zero without the folder of Episode One is not there, and it is said what is missing and where it is`() {
        for (folder in listOf("hl2", "platform", "ep2", "EntropyZero")) File(temp.root, folder).apply { mkdirs() }.let { File(it, "gameinfo.txt").writeText("x") }
        val taken = setOf("hl2", "ep2", "ez")
        assertEquals(null, lacking("hl2", taken))
        for (id in listOf("ep2", "ez")) {
            assertEquals(id, "episodic/gameinfo.txt", lacking(id, taken)!!.file)
            assertEquals(id, "ep1", lacking(id, taken)!!.alsoIn!!.id)
        }
        assertEquals("Episode One was taken and did not bring it", null, lacking("ez", taken + "ep1")!!.alsoIn)
        File(temp.root, "episodic").mkdirs()
        File(temp.root, "episodic/gameinfo.txt").writeText("x")
        for (id in taken) assertEquals(id, null, lacking(id, taken))
    }
}
