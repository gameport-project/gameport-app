package app.gameport.core.ports

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OwnedFoldersTest {
    @get:Rule val temp = TemporaryFolder()

    private lateinit var roots: List<File>
    private lateinit var photo: File

    @Before
    fun setUp() {
        roots = listOf(File(temp.root, "storage/Android/data/app/files/ports"), File(temp.root, "inside/ports"))
        roots.forEach { it.mkdirs() }
        photo = file("storage/DCIM/photo.jpg")
    }

    private fun file(path: String) = File(temp.root, path).apply { parentFile?.mkdirs(); writeText("x") }

    @Test
    fun `the downloads of a port are removed with what they hold`() {
        val game = file("storage/Android/data/app/files/ports/doom/base/a/b.pk4").parentFile!!.parentFile!!
        val other = file("storage/Android/data/app/files/ports/quake/base/c.pak")
        assertTrue(OwnedFolders.removeAround("doom", "base", game, roots))
        assertFalse(game.exists())
        assertTrue(other.exists())
        val inside = file("inside/ports/doom/base/a.pk4").parentFile!!
        assertTrue("the other place they can be", OwnedFolders.removeAround("doom", "base", inside, roots))
        assertFalse(inside.exists())
    }

    @Test
    fun `no name a manifest could give reaches the folders of the player`() {
        val root = roots[0]
        val mine = File(root, "doom").apply { mkdirs() }
        for (folder in listOf(File(mine, "../../../../../../DCIM"), File(mine, "../quake"), File(mine, ".."), mine, root, File(temp.root, "storage/DCIM"), temp.root, File(""))) {
            assertFalse(folder.path, OwnedFolders.removeAround("doom", "base", folder, roots))
        }
        for (id in listOf("../../../../../DCIM", "..", ".", "", "a/b")) {
            assertFalse(id, OwnedFolders.removeAround(id, "base", File(root, "$id/photo.jpg"), roots))
            assertNull(id, OwnedFolders.child(root, id))
            assertFalse(id, OwnedFolders.removeChild(root, id))
        }
        assertTrue(photo.exists() && mine.isDirectory)
    }

    @Test
    fun `a link leads nowhere`() {
        val root = roots[0]
        Files.createSymbolicLink(File(root, "doom").toPath(), photo.parentFile!!.toPath())
        assertNull(OwnedFolders.child(root, "doom"))
        assertFalse(OwnedFolders.removeAround("doom", "base", File(root, "doom/photo.jpg"), roots))
        File(root, "quake").mkdirs()
        Files.createSymbolicLink(File(root, "quake/base").toPath(), photo.parentFile!!.toPath())
        assertFalse(OwnedFolders.removeAround("quake", "base", File(root, "quake/base"), roots))
        assertTrue(photo.exists())
    }

    @Test
    fun `a link in the downloads goes with them, and what it leads to stays`() {
        file("inside/ports/doom/base/a.pk4")
        val game = File(roots[1], "doom/base")
        Files.createSymbolicLink(File(game, "link").toPath(), photo.parentFile!!.toPath())
        assertTrue(OwnedFolders.removeAround("doom", "base", game, roots))
        assertFalse(game.exists())
        assertTrue(photo.exists())
    }

    @Test
    fun `files are only taken from the downloads of the port, or from its own folder`() {
        val to = File(temp.root, "storage/Doom").apply { mkdirs() }
        fun from(folder: File, moved: Boolean = false, manual: Boolean = false) = OwnedFolders.mayTake(Placement("doom", "base", folder.path, manual, moved = moved), to, roots)
        assertTrue(from(File(roots[0], "doom/base")))
        assertFalse(from(File(roots[0], "quake/base")))
        assertFalse(from(photo.parentFile!!))
        assertFalse(from(File(roots[0], "doom/../../../../../../DCIM")))
        assertTrue(from(to, moved = true))
        assertFalse(from(photo.parentFile!!, moved = true))
        assertTrue("a copy is only read", from(photo.parentFile!!, manual = true))
        assertNotNull(OwnedFolders.child(roots[0], "doom"))
        assertEquals("doom.base", OwnedFolders.noteName("doom", "base"))
    }

    @Test
    fun `the whole download goes when the game was in a folder of it`() {
        val game = file("inside/ports/sourcevr/ez/Entropy Zero/EntropyZero/gameinfo.txt").parentFile!!.parentFile!!
        file("inside/ports/sourcevr/ez/Entropy Zero/hl2.exe")
        val other = file("inside/ports/sourcevr/ep2/ep2/gameinfo.txt")
        assertFalse("the downloads of another game", OwnedFolders.removeAround("sourcevr", "ep2", game, roots))
        assertFalse(OwnedFolders.removeAround("sourcevr", "../../../storage/DCIM", photo, roots))
        assertTrue(OwnedFolders.mayTake(Placement("sourcevr", "ez", game.path, manual = false), temp.root, roots))
        assertTrue(OwnedFolders.removeAround("sourcevr", "ez", game, roots))
        assertFalse(File(roots[1], "sourcevr/ez").exists())
        assertTrue(other.exists() && photo.exists())
    }
}
