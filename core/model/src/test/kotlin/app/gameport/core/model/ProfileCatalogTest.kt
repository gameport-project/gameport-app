package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same facts as `xrlayer/test/profile_signature_test.cpp` checks on the layer's copy of the catalog: both are written by scripts/gen_profile_catalog.py. */
class ProfileCatalogTest {
    @Test
    fun `the devices' controllers are in the catalog with what they really have`() {
        val pico4 = ProfileCatalog.controls("/interaction_profiles/bytedance/pico4_controller")
        assertTrue(pico4.contains("/user/hand/left/input/x/click"))
        assertTrue(pico4.contains("/user/hand/left/input/menu/click"))
        assertFalse(pico4.contains("/user/hand/left/input/thumbrest/touch"))
        assertFalse(pico4.contains("/user/hand/right/input/menu/click"))
        assertTrue(ProfileCatalog.controls("/interaction_profiles/bytedance/pico_neo3_controller").contains("/user/hand/right/input/menu/click"))
        assertTrue(ProfileCatalog.controls("/interaction_profiles/oculus/touch_controller").contains("/user/hand/left/input/thumbrest/touch"))
        assertTrue("/interaction_profiles/bytedance/pico_ultra_controller_bd" in ProfileCatalog.names)
    }

    @Test
    fun `the controls of the system are apart`() {
        val pico4 = "/interaction_profiles/bytedance/pico4_controller"
        assertFalse(ProfileCatalog.controls(pico4).any { it.endsWith("/system/click") })
        assertTrue(ProfileCatalog.system(pico4).contains("/user/hand/right/input/system/click"))
        assertEquals(emptyList<String>(), ProfileCatalog.controls("/interaction_profiles/valve/frame_controller_valve"))  // not in the registry
        assertTrue(ProfileCatalog.names.size >= 30)
    }
}
