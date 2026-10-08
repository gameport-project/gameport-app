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
}
