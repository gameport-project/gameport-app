package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ManualFilesTest {
    @get:Rule val folder = TemporaryFolder()

    private val source = DataSource("hl2", "steam", include = listOf("hl2/**", "platform/**"), keyFiles = listOf("hl2/gameinfo.txt"))

    private fun file(path: String, text: String = "x") = File(folder.root, path).apply { parentFile?.mkdirs(); writeText(text) }

    @Test
    fun `the game is found where the player pointed, under it, or around the folder they pointed at`() {
        file("hl2/gameinfo.txt"); file("platform/a.txt")
        assertEquals(folder.root, ManualFiles.locate(folder.root, source))
        file("Games/Half-Life 2/hl2/gameinfo.txt"); file("Games/Half-Life 2/platform/a.txt"); file("Games/Half-Life 2/hl2/b.vpk")
        // Pointed at the folder that holds the copy: the copy with the most files is the one.
        assertEquals(File(folder.root, "Games/Half-Life 2"), ManualFiles.locate(File(folder.root, "Games"), source))
        // Pointed at one of the game's own folders: the folder around it.
        assertEquals(File(folder.root, "Games/Half-Life 2"), ManualFiles.locate(File(folder.root, "Games/Half-Life 2/hl2"), source))
    }

    @Test
    fun `a folder without the game is not the game`() {
        file("Other/readme.txt")
        assertNull(ManualFiles.locate(folder.root, source))
        assertNull(ManualFiles.locate(File(folder.root, "nowhere"), source))
    }

    @Test
    fun `the key files tell a game that is not all there, and a list of files makes the check stricter`() {
        file("hl2/a.vpk"); file("platform/b.txt")
        assertEquals(ManualFiles.Check.Missing(listOf("hl2/gameinfo.txt")), ManualFiles.check(folder.root, source, null))
        file("hl2/gameinfo.txt")
        assertEquals(ManualFiles.Check.Unverified, ManualFiles.check(folder.root, source, null))
        assertEquals(ManualFiles.Check.Complete, ManualFiles.check(folder.root, source, mapOf("hl2/a.vpk" to setOf(1L, 9L), "platform/b.txt" to setOf(1L))))
        val missing = ManualFiles.check(folder.root, source, mapOf("hl2/a.vpk" to setOf(1L), "hl2/c.vpk" to setOf(5L), "other/d" to setOf(5L)))
        assertTrue(missing is ManualFiles.Check.Missing)
        assertEquals(listOf("hl2/c.vpk"), (missing as ManualFiles.Check.Missing).files)
    }

    @Test
    fun `an empty file is a file that is not there`() {
        file("hl2/gameinfo.txt", ""); file("hl2/a.vpk")
        assertEquals(ManualFiles.Check.Missing(listOf("hl2/gameinfo.txt")).let { it.files }, (ManualFiles.check(folder.root, source.copy(keyFiles = emptyList()), mapOf("hl2/gameinfo.txt" to setOf(3L))) as ManualFiles.Check.Missing).files)
    }
}
