package app.gameport.core.ports

import app.gameport.core.catalog.Destination
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortDestinationTest {
    private val storage = File("/storage/emulated/0")

    @Test
    fun `a free folder is under the storage and needs nothing`() {
        val d = PortDestination.resolve(Destination("free-folder", "Download/SourceVRPort/common"), "com.x", storage)!!
        assertEquals(File(storage, "Download/SourceVRPort/common"), d.folder)
        assertFalse(d.needsAllFilesAccess)
    }

    @Test
    fun `an expansion folder is the one of the package of the port`() {
        val d = PortDestination.resolve(Destination("obb-folder", null), "com.example.port", storage)!!
        assertEquals(File(storage, "Android/obb/com.example.port"), d.folder)
        assertFalse(d.needsAllFilesAccess)
        assertNull("without a package there is no folder", PortDestination.resolve(Destination("obb-folder", null), null, storage))
    }

    @Test
    fun `a folder at the root needs the access to all files`() {
        val d = PortDestination.resolve(Destination("root-folder", "/Quake2Quest"), "com.x", storage)!!
        assertEquals(File(storage, "Quake2Quest"), d.folder)
        assertTrue(d.needsAllFilesAccess)
        assertNull(PortDestination.resolve(Destination("root-folder", null), "com.x", storage))
    }

    @Test
    fun `when the port copies the files itself, or the place is out of reach, GamePort places nothing`() {
        assertNull(PortDestination.resolve(Destination("app-picker"), "com.x", storage))
        assertNull(PortDestination.resolve(Destination("adb-only", "/data/local/tmp/x"), "com.x", storage))
        assertNull(PortDestination.resolve(null, "com.x", storage))
    }

    @Test
    fun `where a folder really leads is looked at again, whatever was checked before`() {
        for (path in listOf("/./Android/data/x", "/a/../Android/data/x", "/../x", "/DCIM", "/android/data")) assertNull(path, PortDestination.resolve(Destination("root-folder", path), "com.x", storage))
        for (path in listOf("Android/data/x", "a/../../x", "Pictures")) assertNull(path, PortDestination.resolve(Destination("free-folder", path), "com.x", storage))
        for (path in listOf("../com.other", "../../data/com.other")) assertNull(path, PortDestination.resolve(Destination("obb-folder", path), "com.x", storage))
        assertNull(PortDestination.resolve(Destination("obb-folder", null), "../data/com.other", storage))
    }

    @Test
    fun `a link to a folder of an app is not followed`() {
        val root = java.nio.file.Files.createTempDirectory("storage").toFile()
        try {
            File(root, "Android/data/com.other").mkdirs()
            java.nio.file.Files.createSymbolicLink(File(root, "Port").toPath(), File(root, "Android/data/com.other").toPath())
            assertNull(PortDestination.resolve(Destination("root-folder", "/Port"), "com.x", root))
        } finally {
            root.deleteRecursively()
        }
    }
}
