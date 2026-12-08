package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XrStringsTest {
    private fun scan(vararg parts: String): Set<String> {
        val bytes = java.io.ByteArrayOutputStream()
        for (part in parts) {
            bytes.write(part.toByteArray(Charsets.US_ASCII))
            bytes.write(byteArrayOf(0, 1, 2))
        }
        return linkedSetOf<String>().also { XrStrings.scan(bytes.toByteArray().inputStream(), it) }
    }

    @Test
    fun `profiles, paths and key names are found between the bytes of a library`() {
        val found = scan(
            "/interaction_profiles/valve/frame_controller",
            "/user/hand/left/input/view/click",
            "OculusTouch_Left_X_Click",
            "ValveIndex_Right_Trackpad_Force",
            "FrameRate_Target",  // not a controller key
            "some text without anything",
        )
        assertEquals(setOf("/interaction_profiles/valve/frame_controller", "/user/hand/left/input/view/click", "OculusTouch_Left_X_Click", "ValveIndex_Right_Trackpad_Force"), found)
    }

    @Test
    fun `strings written one after another are told apart`() {
        val found = scan("xx/interaction_profiles/oculus/touch_controller/user/hand/right/input/a/click/user/hand/left/input/y/click")
        assertTrue(found.toString(), found.contains("/interaction_profiles/oculus/touch_controller"))
        assertTrue(found.toString(), found.contains("/user/hand/right/input/a/click"))
        assertTrue(found.toString(), found.contains("/user/hand/left/input/y/click"))
    }

    @Test
    fun `the text groups them and says what it read`() {
        val text = XrStrings.text(listOf("lib/arm64-v8a/libUE4.so"), setOf("/user/hand/left/input/x/click", "/interaction_profiles/khr/simple_controller", "OculusTouch_Left_Y_Click"))
        assertTrue(text, text.startsWith("Read from: lib/arm64-v8a/libUE4.so\n"))
        assertTrue(text, text.contains("OpenXR interaction profiles (1):\n  /interaction_profiles/khr/simple_controller\n"))
        assertTrue(text, text.contains("Controller key names of the engine (1):\n  OculusTouch_Left_Y_Click\n"))
        assertTrue(XrStrings.text(emptyList(), emptySet()).contains("(no engine library or metadata found in the APK)"))
    }

    @Test
    fun `only the engine's files are read`() {
        assertTrue(XrStrings.isScanned("lib/arm64-v8a/libUE4.so"))
        assertTrue(XrStrings.isScanned("lib/arm64-v8a/libil2cpp.so"))
        assertTrue(XrStrings.isScanned("assets/bin/Data/Managed/Metadata/global-metadata.dat"))
        assertFalse(XrStrings.isScanned("lib/arm64-v8a/libopenxr_loader.so"))
        assertFalse(XrStrings.isScanned("lib/arm64-v8a/libXrApiLayer_gameport.so"))
    }
}
