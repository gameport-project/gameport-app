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
}
