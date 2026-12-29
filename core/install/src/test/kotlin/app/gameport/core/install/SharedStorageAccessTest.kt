package app.gameport.core.install

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedStorageAccessTest {
    @Test
    fun `android 10 goes by the permission`() {
        assertTrue(SharedStorageAccess.usesPermission(29))
        assertFalse(SharedStorageAccess.granted(29, permissionGranted = { false }, managesAllFiles = { error("not on this version") }))
        assertTrue(SharedStorageAccess.granted(29, permissionGranted = { true }, managesAllFiles = { error("not on this version") }))
    }

    @Test
    fun `android 11 and later go by the access to all files`() {
        assertFalse(SharedStorageAccess.usesPermission(30))
        assertFalse(SharedStorageAccess.granted(34, permissionGranted = { error("not on this version") }, managesAllFiles = { false }))
        assertTrue(SharedStorageAccess.granted(30, permissionGranted = { error("not on this version") }, managesAllFiles = { true }))
    }
}
