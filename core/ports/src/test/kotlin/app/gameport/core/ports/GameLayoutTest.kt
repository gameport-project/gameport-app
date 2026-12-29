package app.gameport.core.ports

import app.gameport.core.catalog.CatalogLoader
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.DataSpec
import app.gameport.core.catalog.VerifyFile
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameLayoutTest {
    @get:Rule val temp = TemporaryFolder()

    /** The games of SourceVR as the app carries them. */
    private val sourceVr = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "core/catalog/src/main/assets/catalog") }.first { it.isDirectory }.let { root ->
        CatalogLoader.load(File(root, "index.json").readText()) { File(root, it).readBytes() }.ports.first { it.id == "sourcevr" }.data!!
    }
    private val zero = sourceVr.sources.first { it.id == "ez" }

    private val bare = listOf("EntropyZero/gameinfo.txt", "EntropyZero/maps/az_c1_1.bsp", "readme.txt")
    private val around = listOf("Entropy Zero/hl2.exe", "Entropy Zero/bin/engine.dll", "Entropy Zero/vr/ez1vr.bat") + bare.map { "Entropy Zero/$it" }

    private fun download(name: String, paths: List<String>) = File(temp.root, name).also { root -> paths.forEach { File(root, it).apply { parentFile?.mkdirs(); writeText("data of $it") } } }

    @Test
    fun `Entropy Zero is found whether Steam has a folder around it or not`() {
        assertEquals("", GameLayout.of(bare, zero))
        assertEquals("Entropy Zero/", GameLayout.of(around, zero))
        for ((name, paths) in mapOf("bare" to bare, "around" to around)) {
            val from = download(name, paths)
            val to = File(temp.root, "$name-port")
            FilePlacement.place(GameLayout.rootIn(from, zero), to, zero.include, zero.rename)
            assertEquals(setOf("EntropyZero/gameinfo.txt", "EntropyZero/maps/az_c1_1.bsp"), FilePlacement.pathsOf(to).toSet())
        }
    }

    @Test
    fun `a game with nothing for the port is known by its list, before anything is downloaded`() {
        assertNull(GameLayout.of(listOf("Entropy Zero/hl2.exe", "other/file.txt"), zero))
        assertNull(GameLayout.of(emptyList(), zero))
        assertNull("too deep to be the game", GameLayout.of(listOf("a/b/c/EntropyZero/gameinfo.txt"), zero))
    }

    @Test
    fun `a game that is where it should be is taken there, whatever copy is deeper`() {
        val quake = DataSource("steam", "steam", include = listOf("id1/*.pak"), keyFiles = listOf("id1/pak0.pak", "id1/pak1.pak"))
        assertEquals("", GameLayout.of(listOf("Id1/PAK0.PAK", "Id1/PAK1.PAK", "rerelease/id1/pak0.pak", "rerelease/id1/pak1.pak"), quake))
        val hl2 = sourceVr.sources.first { it.id == "hl2" }
        assertEquals("", GameLayout.of(listOf("hl2/gameinfo.txt", "platform/a.vpk", "backup/hl2/gameinfo.txt"), hl2))
        val everything = DataSource("steam", "steam", include = listOf("**"))
        assertEquals("", GameLayout.of(listOf("a/b.txt", "c.txt"), everything))
        assertEquals("", GameLayout.of(listOf("a/b.txt"), DataSource("steam", "steam")))
    }

    @Test
    fun `a port with one game knows it by the files it verifies`() {
        val mafia = DataSource("steam", "steam", include = listOf("**"))
        val data = DataSpec(sources = listOf(mafia), verify = listOf(VerifyFile("Game.exe"), VerifyFile("a1.dta")))
        assertEquals("", GameLayout.of(listOf("game.exe", "A1.dta", "maps/x"), mafia, GameLayout.proofs(data, mafia)))
        assertEquals("Mafia/", GameLayout.of(listOf("Mafia/game.exe", "Mafia/A1.dta", "readme.txt"), mafia, GameLayout.proofs(data, mafia)))
        assertEquals("not those of another game", zero.keyFiles, GameLayout.proofs(sourceVr, zero))
    }

    @Test
    fun `long lists are read quickly`() {
        val many = (1..60_000).map { "Entropy Zero/hl2/materials/folder$it/file$it.vtf" } + around
        val start = System.currentTimeMillis()
        assertEquals("Entropy Zero/", GameLayout.of(many, zero))
        assertTrue(System.currentTimeMillis() - start < 5_000)
    }

    @Test
    fun `the player's copy of Entropy Zero is taken from its own folder or the one around, before Episode One is there`() {
        val port = File(temp.root, "port")
        val placer = PortPlacer(PlacementJournal(File(temp.root, "journal")), room = { Long.MAX_VALUE }) { _, _, _ -> }
        fun import(folder: File) = ManualImport(PlacementJournal(File(temp.root, "journal")), placer, room = { Long.MAX_VALUE }).run("sourcevr", zero, folder, port, null, margin = 0L)
        val expected = setOf("EntropyZero/gameinfo.txt", "EntropyZero/maps/az_c1_1.bsp")
        for (folder in listOf(File(download("mine", bare), "EntropyZero"), File(temp.root, "mine"), download("steam", around), File(temp.root, "steam/Entropy Zero"))) {
            port.deleteRecursively()
            assertNull(folder.path, import(folder))
            assertEquals(folder.path, expected, FilePlacement.pathsOf(port).toSet())
        }
        File(temp.root, "mine/EntropyZero/gameinfo.txt").delete()
        port.deleteRecursively()
        assertEquals("its own key file is still asked for", PortError.MANUAL_INCOMPLETE, import(File(temp.root, "mine")))
    }
}
