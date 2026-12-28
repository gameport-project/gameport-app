package app.gameport.core.ports

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FilePlacementTest {
    @get:Rule val folder = TemporaryFolder()

    private fun downloaded(vararg files: String): File = folder.newFolder("download").also { root ->
        files.forEach { File(root, it).apply { parentFile?.mkdirs(); writeText("data of $it") } }
    }

    @Test
    fun `only the files the manifest keeps are placed, under the same path`() {
        val from = downloaded("hl2/a.vpk", "hl2/maps/b.bsp", "platform/c.txt", "bin/d.dll")
        val to = File(folder.root, "Download/SourceVRPort/common")
        val placed = FilePlacement.place(from, to, listOf("hl2/**", "platform/**"))
        assertEquals(setOf("hl2/a.vpk", "hl2/maps/b.bsp", "platform/c.txt"), placed.toSet())
        assertEquals("data of hl2/maps/b.bsp", File(to, "hl2/maps/b.bsp").readText())
        assertFalse(File(to, "bin/d.dll").exists())
    }

    @Test
    fun `the notes of the downloader are not game files`() {
        val from = downloaded("hl2/a.vpk", ".DepotDownloader/state.bin")
        val placed = FilePlacement.place(from, File(folder.root, "out"), emptyList())
        assertEquals(listOf("hl2/a.vpk"), placed)
    }

    @Test
    fun `a file already there is replaced`() {
        val to = File(folder.root, "out").apply { mkdirs() }
        File(to, "a.txt").writeText("old")
        FilePlacement.place(downloaded("a.txt"), to, emptyList())
        assertEquals("data of a.txt", File(to, "a.txt").readText())
    }

    @Test
    fun `nothing is written outside the destination`() {
        val from = folder.newFolder("download")
        // A name that climbs out, as a hostile manifest could give.
        File(from, "x").mkdirs()
        File(from, "x/..%2Fescape.txt").writeText("no")
        val to = File(folder.root, "out")
        FilePlacement.place(from, to, emptyList())
        assertTrue(to.walkTopDown().filter { it.isFile }.all { it.canonicalPath.startsWith(to.canonicalPath) })
        assertFalse(File(folder.root, "escape.txt").exists())
    }

    @Test
    fun `a game is present when the folders its patterns start with hold something`() {
        val to = File(folder.root, "common").apply { mkdirs() }
        assertFalse(FilePlacement.isPresent(to, listOf("hl2/**", "platform/**")))
        File(to, "hl2").mkdirs()
        File(to, "hl2/a.vpk").writeText("x")
        assertFalse("platform is still missing", FilePlacement.isPresent(to, listOf("hl2/**", "platform/**")))
        File(to, "platform").mkdirs()
        File(to, "platform/b.txt").writeText("x")
        assertTrue(FilePlacement.isPresent(to, listOf("hl2/**", "platform/**")))
    }

    @Test
    fun `an empty folder is not a game, and a pattern straight in the folder looks at its files`() {
        val to = File(folder.root, "common").apply { mkdirs() }
        File(to, "hl2").mkdirs()
        assertFalse(FilePlacement.isPresent(to, listOf("hl2/**")))
        assertFalse(FilePlacement.isPresent(to, listOf("*.pak")))
        File(to, "pak0.pak").writeText("x")
        assertTrue(FilePlacement.isPresent(to, listOf("*.pak")))
        assertFalse(FilePlacement.isPresent(File(folder.root, "nowhere"), emptyList()))
    }

    @Test
    fun `a folder the port reads under another name is placed under that name`() {
        val from = File(folder.root, "download").apply { mkdirs() }
        File(from, "platform/a.txt").apply { parentFile.mkdirs(); writeText("x") }
        File(from, "portal2/b.txt").apply { parentFile.mkdirs(); writeText("x") }
        val to = File(folder.root, "common")
        val placed = FilePlacement.place(from, to, listOf("platform/**", "portal2/**"), mapOf("platform" to "portal2_platform"))
        assertEquals(setOf("portal2_platform/a.txt", "portal2/b.txt"), placed.toSet())
        assertTrue(File(to, "portal2_platform/a.txt").isFile)
        assertFalse(File(to, "platform").exists())
        assertTrue(FilePlacement.isPresent(to, listOf("portal2/**", "platform/**"), mapOf("platform" to "portal2_platform")))
    }

    private val quake2 = app.gameport.core.catalog.DataSource("steam", "steam", include = listOf("baseq2/*.pak"), rename = mapOf("baseq2" to ""), keyFiles = listOf("baseq2/pak0.pak"))
    private val demo = listOf(app.gameport.core.catalog.VerifyFile("pak0.pak", listOf(4L)))

    private fun port(vararg files: Pair<String, String>): File = File(folder.root, "Quake2Quest").also { root ->
        files.forEach { (path, text) -> File(root, path).apply { parentFile?.mkdirs(); writeText(text) } }
    }

    @Test
    fun `a folder the port does not have is dropped, whatever its case`() {
        val to = File(folder.root, "Quake2Quest")
        assertEquals(setOf("pak0.pak", "pak1.pak"), FilePlacement.place(downloaded("baseq2/pak0.pak", "BASEQ2/pak1.pak", "baseq2/readme.txt"), to, quake2.include, quake2.rename).toSet())
        assertTrue(FilePlacement.isPresent(to, quake2.include, quake2.rename))
        assertEquals(setOf("pak0.pak", "pak1.pak"), FilePlacement.planInPlace(to, quake2.include, quake2.rename).map { it.path }.toSet())
    }

    @Test
    fun `files left in the folder the port does not read are moved, the demo giving way`() {
        val to = port("baseq2/pak0.pak" to "full game", "baseq2/pak1.pak" to "patch", "baseq2/save.txt" to "mine", "pak0.pak" to "demo", "pak6.pak" to "of the port")
        val found = FilePlacement.misplaced(to, quake2, demo)
        assertEquals(setOf("pak0.pak", "pak1.pak"), found.map { it.path }.toSet())
        FilePlacement.put(found, to, to, move = true)
        assertEquals("full game", File(to, "pak0.pak").readText())
        assertEquals("patch", File(to, "pak1.pak").readText())
        assertEquals("mine", File(to, "baseq2/save.txt").readText())
        assertEquals("of the port", File(to, "pak6.pak").readText())
        assertEquals("nothing is left to do", emptyList<FilePlacement.Item>(), FilePlacement.misplaced(to, quake2, demo))
    }

    @Test
    fun `a file of the player's that is not the demo is never replaced`() {
        val to = port("baseq2/pak0.pak" to "full game", "pak0.pak" to "the player's full game")
        assertEquals(emptyList<FilePlacement.Item>(), FilePlacement.misplaced(to, quake2, demo))
        assertTrue(UserFiles.isTheGame(to, demo.single()))
    }

    @Test
    fun `the demo is not the game, and is not moved as if it were`() {
        val to = port("pak0.pak" to "demo", "baseq2/pak0.pak" to "demo")
        assertFalse(UserFiles.isTheGame(to, demo.single()))
        assertEquals(emptyList<FilePlacement.Item>(), FilePlacement.misplaced(to, quake2, demo))
        assertFalse(UserFiles.isTheGame(File(folder.root, "nowhere"), demo.single()))
    }

    @Test
    fun `the names of the storage have no case, the demo gives way to PAK0`() {
        val to = port("baseq2/PAK0.PAK" to "full game", "baseq2/Pak1.pak" to "patch", "pak0.pak" to "demo")
        val found = FilePlacement.misplaced(to, quake2, demo)
        assertEquals(setOf("PAK0.PAK", "Pak1.pak"), found.map { it.path }.toSet())
        FilePlacement.put(found, to, to, move = true)
        assertEquals("full game", File(to, "PAK0.PAK").readText())
        assertEquals(listOf(4L), FilePlacement.demoSizes(demo, "Pak0.PAK"))
        val mine = port("baseq2/PAK0.PAK" to "demo")
        assertEquals("a demo is not moved as if it were the game", emptyList<FilePlacement.Item>(), FilePlacement.misplaced(mine, quake2, demo))
    }

    @Test
    fun `what is moved is only taken from inside its folder`() {
        val photos = File(folder.root, "DCIM").apply { mkdirs() }
        File(photos, "a.jpg").writeText("photo")
        val from = downloaded("a.txt")
        java.nio.file.Files.createSymbolicLink(File(from, "link").toPath(), photos.toPath())
        val to = File(folder.root, "out")
        for (path in listOf("../DCIM/a.jpg", "link/a.jpg")) {
            org.junit.Assert.assertThrows(java.io.IOException::class.java) { FilePlacement.put(listOf(FilePlacement.Item(path, "b.jpg", 5)), from, to, move = true) }
        }
        assertEquals("photo", File(photos, "a.jpg").readText())
        assertFalse(File(to, "b.jpg").exists())
    }
}
