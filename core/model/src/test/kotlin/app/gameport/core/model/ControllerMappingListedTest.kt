package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the developer's list names for a game is what Automatic gives, and the player's own choice stays above it. */
class ControllerMappingListedTest {
    private val frame = ControllerProfile("/interaction_profiles/valve/frame_controller_valve", 44)
    private val quest = ControllerProfile("/interaction_profiles/oculus/touch_controller", 33)
    private val frameControls = listOf(ControlRef(Hand.RIGHT, "a"), ControlRef(Hand.LEFT, "dpad_up"))
    private val questControls = listOf(ControlRef(Hand.RIGHT, "a"))

    /** A game with both tables, started once on a Quest with nothing chosen: it read its own. */
    private val ran = ControllerMapping().withDetected(
        controls = frameControls, source = "valve", both = true, silent = false, profiles = listOf(quest, frame), used = "native", result = "applied", present = "auto",
        table = quest.path, tableControls = questControls, frameControls = frameControls, touchControls = questControls, nativeControls = questControls, family = "meta",
    )

    @Test
    fun `the list puts the Steam Frame's controls in force where the player chose nothing`() {
        val listed = ran.withListed(PresentedControllers.FRAME)
        assertEquals(PresentedControllers.AUTO, listed.presented)
        assertEquals(PresentedControllers.FRAME, listed.forLayer("meta"))
        assertEquals("frame", listed.used)
        assertTrue(listed.translated && !listed.forced && !listed.showsRealTable)
    }

    @Test
    fun `a start with the listed controls is what the page shows, and taking the list away brings back what was there`() {
        val started = ran.withListed(PresentedControllers.FRAME).withDetected(
            controls = frameControls, source = "valve", both = true, silent = false, used = "frame", result = "applied", present = "frame", family = "meta",
        )
        assertEquals("frame", started.used)
        assertEquals("native", started.withListed(PresentedControllers.AUTO).used)
    }

    @Test
    fun `on a Quest the player can take the game's own controls back, which asks the layer for nothing`() {
        val back = ran.withListed(PresentedControllers.FRAME).withPresented(PresentedControllers.TOUCH)
        assertEquals(PresentedControllers.AUTO, back.forLayer("meta"))
        assertEquals("native", back.used)
        assertTrue(back.showsRealTable)
        assertFalse(back.translated)
        // The layer was asked for nothing and says so: it stands for the choice in force.
        val started = back.withDetected(
            controls = frameControls, source = "valve", both = true, silent = false, used = "native", result = "applied", present = "auto",
            table = quest.path, tableControls = questControls, family = "meta",
        )
        assertTrue(started.showsRealTable)
    }

    @Test
    fun `the switch of the Steam Frame's controls shows the list and can turn it off`() {
        val listed = ControllerMapping().withListed(PresentedControllers.FRAME)
        assertTrue(listed.useFrame)
        assertFalse(listed.withUseFrame(false).useFrame)
    }

    @Test
    fun `what the list said is kept with the record`() {
        val listed = ran.withListed(PresentedControllers.FRAME)
        val read = ControllerMappingCodec.decode(ControllerMappingCodec.encode(listed))
        assertEquals(PresentedControllers.FRAME, read.listed)
        assertEquals(PresentedControllers.AUTO, read.presented)
        assertEquals("native", read.withListed(PresentedControllers.AUTO).used)
    }

    @Test
    fun `the mapping named by the list applies until the player chooses a link of their own`() {
        val game = ControllerMapping(source = "valve", detected = listOf(ControlRef(Hand.RIGHT, "a"), ControlRef(Hand.RIGHT, "x")), listedMapping = "right:a>right:b;right:x>right:a")
        assertEquals(listOf(ControlRef(Hand.RIGHT, "b")), game.targetsFor(ControlRef(Hand.RIGHT, "a")))
        assertTrue(game.layerConfig().contains("right:a=right:b"))
        val own = game.copy(enabled = true, overrides = mapOf("right:a" to "left:x"))
        assertEquals(listOf(ControlRef(Hand.LEFT, "x")), own.targetsFor(ControlRef(Hand.RIGHT, "a")))
        assertEquals("right:a=left:x", own.layerConfig())
        assertEquals("", game.copy(listedMapping = "").layerConfig())
    }

    @Test
    fun `a preset named by the list is applied to the controls the game uses`() {
        val game = ControllerMapping(source = "valve", detected = listOf(ControlRef(Hand.RIGHT, "x"), ControlRef(Hand.RIGHT, "y")), listedMapping = "faces")
        assertEquals(listOf(ControlRef(Hand.LEFT, "x")), game.targetsFor(ControlRef(Hand.RIGHT, "x")))
        assertTrue(game.layerConfig().contains("right:y=left:y"))
    }
}
