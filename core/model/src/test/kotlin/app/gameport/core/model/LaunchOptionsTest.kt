package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchOptionsTest {
    private val normal = LaunchOption("-windowed", "Normal mode", vr = false)
    private val vr = LaunchOption("vrmode", "VR mode", vr = true)
    private val options = listOf(normal, vr)

    @Test
    fun `an entry is for VR when its type says so or the developer calls it that`() {
        assertTrue(LaunchOptions.isVr("vr", null))
        assertTrue(LaunchOptions.isVr("OpenXR", null))
        assertTrue(LaunchOptions.isVr(null, "Quantum Void VR mode"))
        assertFalse(LaunchOptions.isVr("default", "Quantum Void normal mode"))
        assertFalse(LaunchOptions.isVr(null, "Overview mode"))
    }

    @Test
    fun `words that negate VR do not make an entry VR`() {
        assertFalse(LaunchOptions.isVr(null, "Play without VR"))
        assertFalse(LaunchOptions.isVr(null, "Non-VR mode"))
        assertFalse(LaunchOptions.isVr(null, "No VR"))
        assertFalse(LaunchOptions.isVr(null, "Flat screen (VR not needed)"))
        assertFalse(LaunchOptions.isVr(null, "Play in VR", arguments = "-novr"))
        assertFalse(LaunchOptions.isVr(null, null, arguments = "-nohmd"))
        assertFalse(LaunchOptions.isVr(null, "Jouer sans VR"))
        assertTrue(LaunchOptions.isVr(null, "Play in VR", arguments = "-vr"))
        assertTrue(LaunchOptions.isVr(null, "No tutorial, VR mode"))
    }

    @Test
    fun `a type Steam gives decides, whatever the words say`() {
        assertTrue(LaunchOptions.isVr("vr", "Non-VR mode"))
        assertFalse(LaunchOptions.isVr("default", "Play in VR"))
    }

    @Test
    fun `without a choice a VR game gets the options meant for VR`() {
        assertEquals(listOf("vrmode"), LaunchOptions.chosen(options, picked = null, isVr = true))
        assertEquals(listOf("vrmode"), LaunchOptions.chosen(options, picked = null, isVr = null))
    }

    @Test
    fun `without a choice a flat game gets nothing`() {
        assertEquals(emptyList<String>(), LaunchOptions.chosen(options, picked = null, isVr = false))
    }

    @Test
    fun `the player's choice wins, even an empty one, and keeps Steam's order`() {
        assertEquals(listOf("-windowed", "vrmode"), LaunchOptions.chosen(options, picked = setOf("vrmode", "-windowed"), isVr = true))
        assertEquals(emptyList<String>(), LaunchOptions.chosen(options, picked = emptySet(), isVr = true))
        assertEquals(listOf("-windowed"), LaunchOptions.chosen(options, picked = setOf("-windowed"), isVr = false))
    }

    @Test
    fun `a choice for an argument Steam no longer lists is dropped`() {
        assertEquals(emptyList<String>(), LaunchOptions.chosen(options, picked = setOf("gone"), isVr = true))
    }

    @Test
    fun `the extra holds the arguments side by side, or nothing`() {
        assertEquals("-windowed vrmode", LaunchOptions.unityExtra(listOf("-windowed", "vrmode")))
        assertNull(LaunchOptions.unityExtra(emptyList()))
    }

    /** What Steam lists for games of the library, as it lists them: the type VR also holds arguments that pick a runtime, a graphics API or a capture. */
    @Test
    fun `only a plain switch for VR, or an option of the Android start, is picked at first`() {
        fun vr(arguments: String, android: Boolean = false) = LaunchOption(arguments, null, vr = true, android = android)
        val suggested = listOf(vr("vrmode"), vr("--vr"), vr("-vr"), vr("-xr"), vr("es_vr", android = true))
        suggested.forEach { assertTrue(it.arguments, LaunchOptions.isSuggested(it)) }
        val offered = listOf(vr("forceSteam"), vr("-d3d11"), vr("-vr -mrc"), vr("-vr -dx11"), vr("-nosteamopenxr"), vr("-vr -windowed -ResX=1280 -ResY=720"))
        offered.forEach { assertFalse(it.arguments, LaunchOptions.isSuggested(it)) }
        assertEquals(emptySet<String>(), LaunchOptions.preselected(offered))
    }

    @Test
    fun `an entry is split into its flags, a value staying with its flag`() {
        assertEquals(listOf("-vr", "-dx11"), LaunchOptions.flags("-vr -dx11"))
        assertEquals(listOf("-vr", "-windowed", "-ResX=1280", "-ResY=720"), LaunchOptions.flags("-vr -windowed -ResX=1280 -ResY=720"))
        assertEquals(listOf("-game x", "-vr"), LaunchOptions.flags("-game x -vr"))
        assertEquals(listOf("vrmode"), LaunchOptions.flags("vrmode"))
        assertEquals(emptyList<String>(), LaunchOptions.flags("  "))
    }

    @Test
    fun `the player's choice comes first, then the developer's list, then Steam's`() {
        assertEquals(LaunchChoice("-windowed", LaunchSource.PLAYER), LaunchOptions.resolve(options, setOf("-windowed"), "-xr", isVr = true))
        assertEquals(LaunchChoice("", LaunchSource.PLAYER), LaunchOptions.resolve(options, emptySet(), "-xr", isVr = true))
        assertEquals(LaunchChoice("-xr -nolog", LaunchSource.LIST), LaunchOptions.resolve(options, null, "-xr -nolog", isVr = true))
        assertEquals(LaunchChoice("", LaunchSource.LIST), LaunchOptions.resolve(options, null, "", isVr = true))
        assertEquals(LaunchChoice("vrmode", LaunchSource.STEAM), LaunchOptions.resolve(options, null, null, isVr = true))
        assertEquals(LaunchChoice("", LaunchSource.NONE), LaunchOptions.resolve(options, null, null, isVr = false))
        assertEquals(LaunchChoice("-xr", LaunchSource.LIST), LaunchOptions.resolve(emptyList(), null, "-xr", isVr = true))
    }

    @Test
    fun `the developer's list is not for a flat game or a device that is not a headset`() {
        assertEquals(LaunchChoice("", LaunchSource.NONE), LaunchOptions.resolve(emptyList(), null, "-xr", isVr = false))
        assertEquals(emptyList<String>(), LaunchOptions.effective(options, null, "-xr", isVr = false))
        assertEquals(listOf("-windowed", "-xr"), LaunchOptions.effective(options, setOf("-windowed", "-xr"), "-xr", isVr = false))
        assertNull(LaunchOptions.applicable("-xr", isVr = false))
        assertNull(LaunchOptions.applicable("", isVr = false))
    }

    @Test
    fun `a flag only the developer's list names can be picked by the player`() {
        assertEquals(listOf("-windowed", "vrmode", "-nolog"), LaunchOptions.offered(listOf(normal, vr), "vrmode -nolog").map { it.arguments })
        assertEquals(listOf("vrmode", "-nolog"), LaunchOptions.effective(options, setOf("-nolog", "vrmode"), "-nolog", isVr = true))
    }

    @Test
    fun `two values of the same switch are never picked together`() {
        assertEquals("-vrmode", LaunchOptions.switchOf("-vrmode openvr"))
        assertEquals(LaunchOptions.switchOf("-ResX=800"), LaunchOptions.switchOf("-resx=1280"))
        assertEquals(setOf("-nolog", "-vrmode oculus"), LaunchOptions.toggled(setOf("-nolog", "-vrmode openvr"), "-vrmode oculus"))
        assertEquals(setOf("-nolog"), LaunchOptions.toggled(setOf("-nolog", "-vrmode openvr"), "-vrmode openvr"))
        assertEquals(setOf("-vr", "-dx11"), LaunchOptions.toggled(setOf("-vr"), "-dx11"))
    }

    @Test
    fun `a choice kept with two values of a switch is put right, the Android one winning`() {
        val openvr = LaunchOption("-vrmode openvr", null, vr = true)
        val oculus = LaunchOption("-vrmode oculus", null, vr = true)
        assertEquals(listOf("-vrmode openvr"), LaunchOptions.chosen(listOf(openvr, oculus), setOf("-vrmode oculus", "-vrmode openvr"), isVr = true))
        assertEquals(listOf("-vrmode oculus"), LaunchOptions.chosen(listOf(openvr, oculus.copy(android = true)), setOf("-vrmode oculus", "-vrmode openvr"), isVr = true))
        assertEquals(listOf("-vrmode openvr"), LaunchOptions.chosen(listOf(openvr.copy(android = true), oculus.copy(android = true)), null, isVr = true))
    }

    @Test
    fun `only a run GamePort started has known arguments`() {
        val list = LaunchChoice("-xr", LaunchSource.LIST)
        val own = LaunchChoice("", LaunchSource.PLAYER)
        assertNull(LaunchRecord().running(10, 1_000).inUse)
        // Asked, not heard from yet: a game that dies before it can speak was still given them.
        val asked = LaunchRecord().asked(list, 1_000)
        assertEquals(list, asked.inUse)
        val running = asked.running(10, 3_000)
        assertEquals(list, running.inUse)
        assertEquals(list, running.running(10, 900_000).inUse)
        // Brought back to the screen with another choice: the process kept the arguments it started with.
        assertEquals(list, running.asked(own, 50_000).running(10, 51_000).inUse)
        assertEquals(own, running.asked(own, 50_000).running(11, 51_000).inUse)
        // Started some other way, whatever GamePort asked long before.
        assertNull(running.running(12, 900_000).inUse)
        assertNull(asked.running(13, 1_000 + LaunchRecord.CLAIM_MS + 1).inUse)
        assertEquals(running, running.running(0, 900_000))
        assertEquals(running, LaunchRecord.fromJson(running.toJson()))
    }

    @Test
    fun `an argument typed by hand is kept and passed`() {
        assertEquals(setOf("-vr", "-log"), LaunchOptions.added(emptySet(), " -vr -log "))
        assertNull(LaunchOptions.added(emptySet(), "  "))
        assertNull(LaunchOptions.added(emptySet(), "-x;rm"))
        assertEquals(listOf("-vr"), LaunchOptions.effective(emptyList(), setOf("-vr"), null, isVr = true))
    }
}
