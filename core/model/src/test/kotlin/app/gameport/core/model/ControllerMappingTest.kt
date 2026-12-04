package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as `xrlayer/test/controller_allocation_test.cpp`: the page shows what the layer does. */
class ControllerMappingTest {
    private fun c(key: String) = ControlRef.parse(key)!!
    private fun set(vararg keys: String) = keys.map(::c).toSet()
    private fun list(vararg keys: String) = keys.map(::c)
    private fun allocate(used: Set<ControlRef>, overrides: Map<ControlRef, List<ControlRef>> = emptyMap()) = ControllerLayout.allocate(used, overrides)

    @Test
    fun `a game made for a Quest and ported uses the D-pad's up and down for Y and X`() {
        val a = allocate(set("left:dpad_up", "left:dpad_down", "right:a", "right:b", "left:thumbstick"))
        assertEquals(list("left:y"), a[c("left:dpad_up")])
        assertEquals(list("left:x"), a[c("left:dpad_down")])
        assertEquals(list("right:a"), a[c("right:a")])
        assertEquals(list("left:thumbstick"), a[c("left:thumbstick")])
        assertTrue(ControllerLayout.shared(a).isEmpty())
    }

    @Test
    fun `a game that uses the D-pad's left and right gets X and Y`() {
        val a = allocate(set("left:dpad_left", "left:dpad_right"))
        assertEquals(list("left:x"), a[c("left:dpad_left")])
        assertEquals(list("left:y"), a[c("left:dpad_right")])
        assertTrue(ControllerLayout.shared(a).isEmpty())
    }

    @Test
    fun `all four directions share when there are not enough buttons`() {
        val a = allocate(set("left:dpad_up", "left:dpad_down", "left:dpad_left", "left:dpad_right"))
        assertEquals(list("left:y"), a[c("left:dpad_up")])
        assertEquals(list("left:x"), a[c("left:dpad_down")])
        assertEquals(list("left:x"), a[c("left:dpad_left")])
        assertEquals(list("left:y"), a[c("left:dpad_right")])
        assertEquals(setOf(c("left:x"), c("left:y")), ControllerLayout.shared(a).keys)
    }

    @Test
    fun `the four face buttons of the Frame each get a button of their own`() {
        val a = allocate(set("right:a", "right:b", "right:x", "right:y"))
        assertEquals(list("right:a"), a[c("right:a")])
        assertEquals(list("right:b"), a[c("right:b")])
        assertEquals(list("left:x"), a[c("right:x")])
        assertEquals(list("left:y"), a[c("right:y")])
        assertTrue(ControllerLayout.shared(a).isEmpty())
    }

    @Test
    fun `face buttons take X and Y first and the D-pad shares them`() {
        val a = allocate(set("right:x", "right:y", "left:dpad_up", "left:dpad_down"))
        assertEquals(list("left:x"), a[c("right:x")])
        assertEquals(list("left:y"), a[c("right:y")])
        assertEquals(list("left:y"), a[c("left:dpad_up")])
        assertEquals(list("left:x"), a[c("left:dpad_down")])
        assertEquals(2, ControllerLayout.shared(a).size)
    }

    @Test
    fun `bumpers go to the squeeze of the same hand and share it with the grip`() {
        val a = allocate(set("left:bumper", "right:bumper"))
        assertEquals(list("left:squeeze"), a[c("left:bumper")])
        assertEquals(list("right:squeeze"), a[c("right:bumper")])
        // The Steam Frame's profile calls them shoulders.
        val s = allocate(set("left:shoulder", "right:shoulder"))
        assertEquals(list("left:squeeze"), s[c("left:shoulder")])
        assertEquals(list("right:squeeze"), s[c("right:shoulder")])
        val b = allocate(set("right:bumper", "right:squeeze"))
        assertEquals(list("right:squeeze"), b[c("right:squeeze")])
        assertEquals(list("right:squeeze"), b[c("right:bumper")])
        assertEquals(2, ControllerLayout.shared(b).getValue(c("right:squeeze")).size)
    }

    @Test
    fun `the right menu goes to the left one, the view button goes to the menu and never to a face button, the right view and unknown controls go nowhere`() {
        val a = allocate(set("right:menu", "left:view", "right:view", "left:steam"))
        assertEquals(list("left:menu"), a[c("right:menu")])
        // Red Matter binds only these two: X and Y of the device are free, but the view button (its pause) still goes to the menu alone: Y must not open the pause.
        assertEquals(list("left:menu"), a[c("left:view")])
        assertTrue(a.getValue(c("right:view")).isEmpty() && a.getValue(c("left:steam")).isEmpty())
    }

    @Test
    fun `the view button shares the menu's control with the right menu whatever face buttons the game uses, and has it to itself when nothing else does`() {
        val busy = allocate(set("right:menu", "left:view", "right:x", "right:y"))
        assertEquals(list("left:menu"), busy[c("right:menu")])
        assertEquals(list("left:menu"), busy[c("left:view")])
        assertEquals(list("left:menu"), allocate(set("left:view"))[c("left:view")])
    }

    @Test
    fun `only what the game uses competes`() {
        assertEquals(mapOf(c("left:dpad_up") to list("left:y")), allocate(set("left:dpad_up")))
        assertTrue(allocate(emptySet()).isEmpty())
    }

    @Test
    fun `the player's choices can be several controls or nowhere, and they take the place of the defaults`() {
        val overrides = mapOf(
            c("left:dpad_up") to ControllerLayout.parseTargets("left:y+left:x"),
            c("right:menu") to ControllerLayout.parseTargets("none"),
        )
        val a = allocate(set("left:dpad_up", "left:dpad_down", "right:menu"), overrides)
        assertEquals(list("left:y", "left:x"), a[c("left:dpad_up")])
        assertTrue(a.getValue(c("right:menu")).isEmpty())
        // The choice took X and Y: the D-pad's down finds none free and shares X.
        assertEquals(list("left:x"), a[c("left:dpad_down")])
    }

    @Test
    fun `a choice is written and read back, several controls joined by a plus`() {
        assertEquals("left:y+left:x", ControllerLayout.encodeTargets(list("left:y", "left:x")))
        assertEquals("none", ControllerLayout.encodeTargets(emptyList()))
        assertEquals(list("left:y", "left:x"), ControllerLayout.parseTargets("left:y+left:x+left:y+bad"))
        assertTrue(ControllerLayout.parseTargets("none").isEmpty())
    }

    @Test
    fun `a mapping uses the defaults until the player customises it`() {
        val used = list("left:dpad_up", "left:dpad_down")
        val off = ControllerMapping(detected = used, enabled = false, overrides = mapOf("left:dpad_up" to "right:a"))
        assertEquals(list("left:y"), off.targetsFor(c("left:dpad_up")))
        val on = off.copy(enabled = true)
        assertEquals(list("right:a"), on.targetsFor(c("left:dpad_up")))
        assertEquals(list("left:x"), on.targetsFor(c("left:dpad_down")))
        assertTrue(on.targetsFor(c("right:menu")).isEmpty())
    }

    @Test
    fun `the page warns about a device button that takes several controls of the game`() {
        val mapping = ControllerMapping(detected = list("right:x", "right:y", "left:dpad_up"))
        assertEquals(setOf(c("left:y")), mapping.sharedTargets().keys)
    }

    @Test
    fun `a customised mapping keeps what the player chose and what it did for the rest, as before the rules changed`() {
        val mapping = ControllerMapping(
            detected = list("left:dpad_up", "left:dpad_down", "right:x", "right:menu", "right:a", "left:view"),
            enabled = true,
            overrides = mapOf("left:dpad_up" to "right:a"),
        )
        val frozen = mapping.frozenAsBefore()
        assertEquals(list("right:a"), frozen.targetsFor(c("left:dpad_up")))
        assertEquals(list("left:x"), frozen.targetsFor(c("left:dpad_down")))
        assertEquals(list("left:menu"), frozen.targetsFor(c("right:menu")))
        assertEquals(list("right:a"), frozen.targetsFor(c("right:a")))
        // Right X and the view button went nowhere before, and still do: the new defaults do not reach them.
        assertTrue(frozen.targetsFor(c("right:x")).isEmpty())
        assertTrue(frozen.targetsFor(c("left:view")).isEmpty())
        // The same mapping changes nothing once frozen.
        assertEquals(frozen, frozen.frozenAsBefore())
    }

    @Test
    fun `a mapping that is not customised follows the defaults and is left as it is`() {
        val mapping = ControllerMapping(detected = list("right:x", "left:dpad_up"), enabled = false)
        assertEquals(mapping, mapping.frozenAsBefore())
        assertEquals(list("left:x"), mapping.targetsFor(c("right:x")))
    }

    @Test
    fun `customising starts from what the game does now and keeps it when the defaults change`() {
        val mapping = ControllerMapping(detected = list("right:x", "right:y", "left:dpad_up"), overrides = mapOf("left:dpad_up" to "right:b"))
        val started = mapping.frozenAsNow().copy(enabled = true)
        assertEquals(list("left:x"), started.targetsFor(c("right:x")))
        assertEquals(list("left:y"), started.targetsFor(c("right:y")))
        // The control the player had chosen for stays theirs.
        assertEquals(list("right:b"), started.targetsFor(c("left:dpad_up")))
        assertEquals(started.overrides.keys, setOf("right:x", "right:y", "left:dpad_up"))
    }

    @Test
    fun `a preset claims its buttons exclusively, displacing whatever else held them, and freezes the rest`() {
        // Arizona: the four face buttons and the whole D-pad. The device has only X and Y on the left, so the D-pad and the faces share them.
        val arizona = ControllerMapping(detected = list("right:a", "right:b", "right:x", "right:y", "left:dpad_up", "left:dpad_down", "left:dpad_left", "left:dpad_right"), source = "valve")
        val vertical = arizona.withPreset(ControllerPreset.DPAD_VERTICAL)
        assertEquals(list("left:y"), vertical.targetsFor(c("left:dpad_up")))
        assertEquals(list("left:x"), vertical.targetsFor(c("left:dpad_down")))
        // The D-pad's left and right are not placed, and they held X and Y, which the preset now claims: they go nowhere.
        assertTrue(vertical.targetsFor(c("left:dpad_left")).isEmpty())
        assertTrue(vertical.targetsFor(c("left:dpad_right")).isEmpty())
        // The faces X and Y shared the same buttons: the vertical D-pad claims them, so those faces are displaced. A and B keep their own buttons.
        assertEquals(list("right:a"), vertical.targetsFor(c("right:a")))
        assertEquals(list("right:b"), vertical.targetsFor(c("right:b")))
        assertTrue(vertical.targetsFor(c("right:x")).isEmpty())
        assertTrue(vertical.targetsFor(c("right:y")).isEmpty())
        assertEquals("dpad_vertical", vertical.preset)
        assertTrue(vertical.enabled)

        // Switching to the horizontal preset replaces, it does not pile up.
        val horizontal = vertical.withPreset(ControllerPreset.DPAD_HORIZONTAL)
        assertTrue(horizontal.targetsFor(c("left:dpad_up")).isEmpty())
        assertTrue(horizontal.targetsFor(c("left:dpad_down")).isEmpty())
        assertEquals(list("left:x"), horizontal.targetsFor(c("left:dpad_left")))
        assertEquals(list("left:y"), horizontal.targetsFor(c("left:dpad_right")))
        assertEquals("dpad_horizontal", horizontal.preset)
        assertEquals(horizontal.chosenPreset, ControllerPreset.DPAD_HORIZONTAL)

        // The faces preset takes X and Y back and displaces the D-pad that held them: one device button, one action.
        val faces = horizontal.withPreset(ControllerPreset.FACE_BUTTONS)
        assertEquals(list("left:x"), faces.targetsFor(c("right:x")))
        assertEquals(list("left:y"), faces.targetsFor(c("right:y")))
        assertTrue(faces.targetsFor(c("left:dpad_left")).isEmpty())
        assertTrue(faces.targetsFor(c("left:dpad_right")).isEmpty())
    }

    @Test
    fun `the table in use is replaced when the layer says which table was used, and left alone when it says nothing`() {
        val first = ControllerMapping().withDetected(emptyList(), "none", false, false, used = "native", table = "/interaction_profiles/bytedance/pico4_controller", tableControls = listOf(c("left:x")))
        assertEquals("/interaction_profiles/bytedance/pico4_controller", first.table)
        assertEquals(listOf(c("left:x")), first.tableControls)
        // An older hook or layer says no table and no table word: what was kept stays.
        val silent = first.withDetected(emptyList(), "none", false, false)
        assertEquals(first.table, silent.table)
        assertEquals(first.tableControls, silent.tableControls)
        // The layer says the Steam Frame's table was used, with no table of the other kind: what was kept goes.
        val frame = first.withDetected(listOf(c("right:a")), "valve", false, false, used = "frame")
        assertEquals("", frame.table)
        assertTrue(frame.tableControls.isEmpty())
    }

    @Test
    fun `the table the game really reads is shown only when it was read through its own, whatever is asked since`() {
        val table = listOf(c("left:x"), c("right:a"))
        val native = ControllerMapping(used = "native", table = "/interaction_profiles/bytedance/pico4_controller", tableControls = table)
        assertTrue(native.showsRealTable)
        assertTrue(native.copy(used = "touch").showsRealTable)
        // Nothing known, or the Steam Frame's table was used: nothing to show.
        assertTrue(!native.copy(tableControls = emptyList()).showsRealTable)
        assertTrue(!native.copy(used = "frame").showsRealTable)
        assertTrue(!native.copy(used = "").showsRealTable)
        // The Steam Frame's controls were asked for and not tried yet: the page shows what they will be, not the old table.
        assertTrue(!native.copy(presented = PresentedControllers.FRAME).showsRealTable)
        // They were asked for and the layer fell back to the game's table: that table is what is read.
        assertTrue(native.copy(presented = PresentedControllers.FRAME, presentedResult = "fallback").showsRealTable)
        // The Quest's controls are chosen: only a table that was read as the Quest's counts, not the one of an earlier run in automatic.
        assertTrue(!native.copy(presented = PresentedControllers.TOUCH).showsRealTable)
        assertTrue(native.copy(presented = PresentedControllers.TOUCH, used = "touch").showsRealTable)
        assertTrue(!native.copy(presented = PresentedControllers.TOUCH, used = "frame").showsRealTable)
    }

    @Test
    fun `choosing the Quest's controls takes the Steam Frame's mapping away, nothing of it is automatic, translated or forced`() {
        val frameOnly = ControllerMapping(detected = listOf(c("right:a")), source = "valve")
        assertTrue(frameOnly.automatic && frameOnly.translated)
        val touch = frameOnly.withPresented(PresentedControllers.TOUCH)
        assertTrue(!touch.automatic && !touch.translated && !touch.forced)
        // A game the layer read through the Quest's controls by itself (nobody chose) is not mapped from the Steam Frame's either.
        assertTrue(!frameOnly.copy(used = "touch").automatic && !frameOnly.copy(used = "touch").translated)
        assertTrue(frameOnly.copy(used = "frame").automatic)
        // A game with both tables whose Quest controls the runtime refused, and that fell back to the Steam Frame's: that mapping is what is in effect, so it is shown as automatic.
        assertTrue(frameOnly.copy(both = true, used = "frame").automatic && frameOnly.copy(both = true, used = "frame").translated)
        // With both tables and the game read through its own, nothing of the Steam Frame's is automatic.
        assertTrue(!frameOnly.copy(both = true, used = "native").automatic && !frameOnly.copy(both = true).automatic)
        // Choosing the Steam Frame's controls puts the mapping back, as forced.
        val frame = frameOnly.withPresented(PresentedControllers.FRAME)
        assertTrue(!frame.automatic && frame.forced && frame.translated)
    }

    @Test
    fun `the Steam Frame's controls are off by default`() {
        val mapping = ControllerMapping(both = true)
        assertTrue(!mapping.useFrame)
    }

    @Test
    fun `forced and automatic are what they were while the choice is automatic`() {
        val valve = ControllerMapping(source = "valve", detected = list("right:a"))
        assertTrue(valve.automatic)
        assertTrue(!valve.forced)
        assertTrue(valve.translated)
        val both = ControllerMapping(source = "valve", both = true, detected = list("right:a"))
        assertTrue(!both.automatic && !both.forced && !both.translated)
        val frame = both.copy(presented = PresentedControllers.FRAME)
        assertTrue(frame.useFrame && frame.forced && frame.translated && !frame.automatic)
        assertTrue(!frame.copy(source = "none").forced)
    }

    @Test
    fun `touch is not the frame forced`() {
        val touch = ControllerMapping(source = "valve", both = true, detected = list("right:a"), presented = PresentedControllers.TOUCH)
        assertTrue(!touch.useFrame && !touch.forced)
    }

    @Test
    fun `turning the frame off does not overwrite a touch choice`() {
        val touch = ControllerMapping(presented = PresentedControllers.TOUCH, presentedResult = "applied")
        assertEquals(touch, touch.withUseFrame(false))
        assertEquals(PresentedControllers.FRAME, touch.withUseFrame(true).presented)
        assertEquals(PresentedControllers.AUTO, ControllerMapping(presented = PresentedControllers.FRAME).withUseFrame(false).presented)
    }

    @Test
    fun `a new choice forgets the result of the previous one`() {
        val m = ControllerMapping(presented = PresentedControllers.TOUCH, presentedResult = "fallback")
        assertEquals("", m.withPresented(PresentedControllers.AUTO).presentedResult)
        assertEquals("fallback", m.withPresented(PresentedControllers.TOUCH).presentedResult)
    }

    @Test
    fun `a report without profiles does not erase what is known`() {
        val known = ControllerMapping(profiles = listOf(ControllerProfile("/p/a", 3)), used = "frame", presentedResult = "applied")
        val older = known.withDetected(list("right:a"), "valve", both = false, silent = false)
        assertEquals(known.profiles, older.profiles)
        assertEquals("frame", older.used)
        assertEquals("applied", older.presentedResult)
        val empty = known.withDetected(list("right:a"), "valve", both = false, silent = false, profiles = emptyList(), used = "", result = "")
        assertEquals(known.profiles, empty.profiles)
        val newer = known.withDetected(list("right:a"), "valve", both = false, silent = false, profiles = listOf(ControllerProfile("/p/b", 4)), used = "touch", result = "fallback")
        assertEquals(listOf(ControllerProfile("/p/b", 4)), newer.profiles)
        assertEquals("touch", newer.used)
        assertEquals("fallback", newer.presentedResult)
    }

    @Test
    fun `detected controls are still sorted and the source kept`() {
        val m = ControllerMapping().withDetected(list("right:b", "left:x"), "touch", both = true, silent = true)
        assertEquals(list("left:x", "right:b"), m.detected)
        assertEquals("touch", m.source)
        assertTrue(m.both && m.silent)
    }

    @Test
    fun `a result for another choice than the one kept is not attributed to it`() {
        val kept = ControllerMapping(presented = PresentedControllers.TOUCH, presentedResult = "applied")
        // The report says it was given frame, the choice now is touch: an old file, the result is left alone.
        val stale = kept.withDetected(list("right:a"), "valve", both = false, silent = false, result = "fallback", present = "frame")
        assertEquals("applied", stale.presentedResult)
        // The same choice: taken.
        val fresh = kept.withDetected(list("right:a"), "valve", both = false, silent = false, result = "fallback", present = "touch")
        assertEquals("fallback", fresh.presentedResult)
        // No present given (an older hook): as before.
        val older = kept.withDetected(list("right:a"), "valve", both = false, silent = false, result = "ignored")
        assertEquals("ignored", older.presentedResult)
        // Automatic reported for an automatic choice.
        val auto = ControllerMapping().withDetected(list("right:a"), "valve", both = false, silent = false, result = "applied", present = "auto")
        assertEquals("applied", auto.presentedResult)
        // An old file of a past choice for a game now set to automatic is not taken either.
        assertEquals("", ControllerMapping().withDetected(list("right:a"), "valve", both = false, silent = false, result = "fallback", present = "frame").presentedResult)
    }

    // The mapping of the report of a Red Matter 2 player: customised for the Steam Frame's table (A and B of the Frame sent to the left X and Y), then the game was presented through its
    // Touch table. The same names mean other buttons there.
    private val frameLinks = mapOf("right:a" to "left:x", "right:b" to "left:y", "right:x" to "right:a", "right:y" to "right:b")
    private val touchControls = list("left:menu", "left:squeeze", "left:thumbstick", "left:trigger", "right:a", "right:b", "right:menu", "right:squeeze", "right:thumbstick", "right:trigger")

    @Test
    fun `links made for the Frame's table are not sent when the game is read through its Touch table`() {
        val mapping = ControllerMapping(
            detected = touchControls, source = "touch", enabled = true, overrides = frameLinks, both = true,
            presented = PresentedControllers.TOUCH, used = "touch",
        )
        assertEquals("", mapping.layerConfig())
    }

    @Test
    fun `links made for the Frame's table are not sent when automatic reads a game that has both tables through the Touch's`() {
        val mapping = ControllerMapping(detected = touchControls, source = "touch", enabled = true, overrides = frameLinks, both = true, used = "touch")
        assertEquals("", mapping.layerConfig())
    }

    @Test
    fun `links made for the Frame's table are sent when the Frame's table is put on the device`() {
        val frame = list("right:a", "right:b", "right:x", "right:y", "left:thumbstick", "left:trigger")
        val forced = ControllerMapping(detected = frame, source = "valve", enabled = true, overrides = frameLinks, both = true, presented = PresentedControllers.FRAME)
        assertTrue(forced.layerConfig().contains("right:a=left:x"))
        val automatic = ControllerMapping(detected = frame, source = "valve", enabled = true, overrides = frameLinks)
        assertTrue(automatic.layerConfig().contains("right:b=left:y"))
    }

    @Test
    fun `a mapping nobody customised sends nothing, and the links come back when the Frame's table is used again`() {
        val frame = list("right:a", "right:b", "right:x", "right:y")
        assertEquals("", ControllerMapping(detected = frame, source = "valve", overrides = frameLinks).layerConfig())
        val kept = ControllerMapping(detected = touchControls, source = "touch", enabled = true, overrides = frameLinks, both = true, presented = PresentedControllers.TOUCH, used = "touch")
        assertEquals("", kept.layerConfig())
        // Back to the Frame's table: the links were kept, not erased.
        val back = kept.copy(detected = frame, source = "valve", presented = PresentedControllers.FRAME, presentedResult = "applied", used = "frame")
        assertTrue(back.layerConfig().contains("right:a=left:x"))
    }

    private fun refs(vararg keys: String) = keys.mapNotNull(ControlRef::parse)

    @Test
    fun `controls of the Steam Frame added to a Quest table are told, a Quest game with its own X and Y is not`() {
        // Red Matter 2 read through its Quest table: X and Y of the right hand and the d-pad came from the Steam Frame's table.
        val added = ControllerMapping(used = "touch", detected = refs("left:thumbstick", "right:a", "right:b", "right:x", "right:y", "left:dpad_up"))
        assertTrue(added.addedFrameControls)
        // Moss II: its Quest table has X and Y on the left hand, nothing was added.
        val own = ControllerMapping(used = "touch", detected = refs("left:x", "left:y", "left:menu", "left:thumbstick", "right:a", "right:b"))
        assertFalse(own.addedFrameControls)
        // The game read through the Steam Frame's table, or through the device's own, never says it.
        assertFalse(ControllerMapping(used = "frame", detected = refs("right:x", "left:dpad_up")).addedFrameControls)
        assertFalse(ControllerMapping(used = "native", detected = refs("right:x")).addedFrameControls)
        assertFalse(ControllerMapping(used = "", detected = refs("right:x")).addedFrameControls)
    }

    @Test
    fun `only the controls of the Steam Frame that a Quest controller lacks are told`() {
        assertTrue(ControlRef.parse("right:x")!!.isFrameOnly())
        assertTrue(ControlRef.parse("right:y")!!.isFrameOnly())
        assertTrue(ControlRef.parse("left:dpad_up")!!.isFrameOnly())
        assertTrue(ControlRef.parse("left:dpad_right")!!.isFrameOnly())
        assertFalse(ControlRef.parse("left:x")!!.isFrameOnly())
        assertFalse(ControlRef.parse("left:y")!!.isFrameOnly())
        assertFalse(ControlRef.parse("right:a")!!.isFrameOnly())
        assertFalse(ControlRef.parse("right:menu")!!.isFrameOnly())
        assertFalse(ControlRef.parse("left:thumbstick")!!.isFrameOnly())
    }

    private val quest = "/interaction_profiles/oculus/touch_controller"
    private val frame = "/interaction_profiles/valve/frame_controller_valve"
    private val pico = "/interaction_profiles/bytedance/pico4_controller"
    private fun controls(vararg keys: String) = keys.map { ControlRef.parse(it)!! }

    /** A game seen once, whichever choice it was started with: its tables are all that is known. */
    private fun known(profiles: List<ControllerProfile>, family: String = "pico", touch: List<ControlRef> = controls("left:menu", "left:trigger", "right:a", "right:b")) = ControllerMapping().withDetected(
        emptyList(), "", false, false, profiles = profiles, family = family,
        frameControls = controls("left:menu", "left:trigger", "right:a", "right:b", "right:x", "right:y", "left:dpad_up", "left:dpad_down"),
        touchControls = touch, nativeControls = controls("left:x", "right:a"),
    )

    @Test
    fun `a game with the Quest's and the Steam Frame's tables, on a Pico, reads the Quest's by Automatic, completed, whichever choice was started`() {
        val m = known(listOf(ControllerProfile(quest, 30), ControllerProfile(frame, 41))).withPresented(PresentedControllers.FRAME).withPresented(PresentedControllers.AUTO)
        assertEquals("touch", m.used)
        assertEquals(quest, m.table)
        assertTrue(m.both)
        assertTrue(m.addedFrameControls)
        assertFalse(m.autoAwaitsLaunch)
        assertTrue(ControlRef(Hand.LEFT, "dpad_up") in m.detected)
    }

    @Test
    fun `a Quest table that binds the left X and Y is read as it is, nothing is added to it`() {
        val m = known(listOf(ControllerProfile(quest, 34), ControllerProfile(frame, 41)), touch = controls("left:x", "left:y", "right:a"))
            .withPresented(PresentedControllers.FRAME).withPresented(PresentedControllers.AUTO)
        assertEquals("touch", m.used)
        assertFalse(m.addedFrameControls)
    }

    @Test
    fun `the Steam Frame's choice reads its table at once, and Automatic is back where it was`() {
        val m = known(listOf(ControllerProfile(quest, 30), ControllerProfile(frame, 41)))
        val frameChoice = m.withPresented(PresentedControllers.FRAME)
        assertEquals("frame", frameChoice.used)
        assertEquals(m.frameControls, frameChoice.detected)
        assertTrue(frameChoice.translated)
        assertEquals(m.detected, frameChoice.withPresented(PresentedControllers.AUTO).detected)
    }

    @Test
    fun `a game with a table of the device's own is read as it is by Automatic`() {
        val m = known(listOf(ControllerProfile(pico, 40), ControllerProfile(quest, 30), ControllerProfile(frame, 41))).withPresented(PresentedControllers.FRAME).withPresented(PresentedControllers.AUTO)
        assertEquals("native", m.used)
        assertEquals(pico, m.table)
        assertEquals(m.nativeControls, m.tableControls)
    }

    @Test
    fun `a game with only the Steam Frame's table reads it by Automatic, and the Touch's choice has no meaning there`() {
        val m = known(listOf(ControllerProfile(frame, 41)))
        assertEquals("frame", m.withPresented(PresentedControllers.FRAME).withPresented(PresentedControllers.AUTO).used)
        assertEquals("ignored", m.withPresented(PresentedControllers.TOUCH).presentedResult)
        assertEquals("frame", m.withPresented(PresentedControllers.TOUCH).used)
    }

    @Test
    fun `a start with a choice is what that choice shows, over the rules`() {
        val m = known(listOf(ControllerProfile(quest, 30), ControllerProfile(frame, 41))).withPresented(PresentedControllers.FRAME)
            .withDetected(controls("right:a"), "touch", true, false, used = "touch", result = "fallback", present = "frame")
        assertEquals("fallback", m.presentedResult)
        assertEquals("touch", m.used)
        // The start made with the Steam Frame's choice is kept for it and shown again after a trip to Automatic.
        val back = m.withPresented(PresentedControllers.AUTO).withPresented(PresentedControllers.FRAME)
        assertEquals("fallback", back.presentedResult)
        assertEquals("touch", back.used)
    }

    @Test
    fun `nothing is told while the game's tables are not known`() {
        val m = ControllerMapping().withPresented(PresentedControllers.FRAME)
        assertTrue(m.detected.isEmpty())
        assertEquals("", m.used)
    }

    @Test
    fun `a report of another choice is kept for it and changes nothing of what the page shows`() {
        val m = known(listOf(ControllerProfile(quest, 30), ControllerProfile(frame, 41))).withPresented(PresentedControllers.AUTO)
        val after = m.withDetected(controls("right:a"), "valve", true, false, used = "frame", present = "frame")
        assertEquals(m.detected, after.detected)
        assertEquals(controls("right:a"), after.runs["frame"]?.detected)
    }
}
