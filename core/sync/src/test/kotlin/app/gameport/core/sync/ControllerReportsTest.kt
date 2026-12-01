package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerReportsTest {
    // The shape of what the layer writes for Red Matter 1 on a Pico 4 Ultra (a few of its 28 bindings), with its Steam Frame's table taken by deduction.
    private val tables = """
        v=1|profiles=4|sets=1|actions=5|bindings=7|truncated=0
        set|s1|gameplay|prio=0|label=Gameplay
        act|a1|s1|bool|sub=-|leftappmenu|label=
        act|a2|s1|bool|sub=-|rightappmenu|label=
        act|a3|s1|float|sub=-|lefttriggeraxis|label=
        act|a4|s1|bool|sub=-|rightriftbutton1over|label=
        act|a5|s1|bool|sub=-|rightriftbutton2over|label=
        prof|p1|/interaction_profiles/ext/eye_gaze_interaction|name_src=runtime|conf=-|proof=-|counter=-|unexplained=-|alt=-|witness=-|n=1|answer=0|verdict=handed_to_runtime|why=controllers_of_another_device
        prof|p2|/interaction_profiles/khr/simple_controller|name_src=runtime|conf=-|proof=-|counter=-|unexplained=-|alt=-|witness=-|n=6|answer=0|verdict=handed_to_runtime|why=controllers_of_another_device
        prof|p3|/interaction_profiles/htc/vive_controller|name_src=runtime|conf=-|proof=-|counter=-|unexplained=-|alt=-|witness=-|n=8|answer=0|verdict=handed_to_runtime|why=controllers_of_another_device
        prof|p4|/interaction_profiles/valve/frame_controller_valve|name_src=deduced|conf=high|proof=left/view/click|counter=-|unexplained=-|alt=-|witness=-|n=28|answer=kept|verdict=translated|why=kind=valve,present=auto,no_table_of_this_device
        target|/interaction_profiles/bytedance/pico4_controller|result=0
        target|/interaction_profiles/bytedance/pico_neo3_controller|result=0
        active|left|runtime=/interaction_profiles/bytedance/pico4_controller|told=/interaction_profiles/valve/frame_controller_valve
        b|p4|a1|left/view/click|bool@click
        b|p4|a2|right/menu/click|bool@click
        b|p4|a3|left/trigger/value|float@value
        b|p4|a4|right/a/touch|bool@touch
        b|p4|a5|right/b/touch|bool@touch
        b|p2|?|left/select/click|?@click
        b|p3|?|left/trackpad|?@trackpad
        dev|a1|left/menu/click|from=left:view|to=/interaction_profiles/bytedance/pico4_controller
        dev|a2|left/menu/click|from=right:menu|to=/interaction_profiles/bytedance/pico4_controller
        dev|a3|left/trigger/value|from=left:trigger|to=/interaction_profiles/bytedance/pico4_controller
        dev|a4|right/a/touch|from=right:a|to=/interaction_profiles/bytedance/pico4_controller
        dev|a5|right/b/touch|from=right:b|to=/interaction_profiles/bytedance/pico4_controller
        dev|a3|left/thumbstick|from=left:thumbstick|to=/interaction_profiles/bytedance/pico4_controller
        dev|a3|left/squeeze/value|from=left:squeeze|to=/interaction_profiles/bytedance/pico4_controller
        dev|a3|right/trigger/value|from=right:trigger|to=/interaction_profiles/bytedance/pico4_controller
        dev|a3|right/squeeze/value|from=right:squeeze|to=/interaction_profiles/bytedance/pico4_controller
        dev|a3|right/thumbstick|from=right:thumbstick|to=/interaction_profiles/bytedance/pico4_controller
    """.trimIndent() + "\n"

    private val usage = """
        v=1|session_s=283|actions_read=5|shown=5|truncated=0
        use|a1|leftappmenu|kind=b|reads=9000|active=9000|nonzero=40|presses=3|max_x=1.00|max_y=-|t1=+31
        use|a3|lefttriggeraxis|kind=f|reads=9000|active=9000|nonzero=800|presses=12|max_x=1.00|max_y=-|t1=+8
        use|a4|rightriftbutton1over|kind=b|reads=9000|active=0|nonzero=0|presses=0|max_x=0.00|max_y=-|t1=-
        pose|a9|left-controller-grip-pose|hand=left|state_reads=815|state_active=812|located=9300|pos_valid=0|ori_valid=9300|t1=-
        src|a1|leftappmenu|n=1|left/menu/click
        src|a4|rightriftbutton1over|n=0|-
        profile|t=+6|left=/interaction_profiles/bytedance/pico4_controller|right=/interaction_profiles/bytedance/pico4_controller
    """.trimIndent() + "\n"

    @Test
    fun `the tables are read whole, every profile with its answer and verdict`() {
        val read = ControllerReports.parseTables(tables)!!
        assertEquals(4, read.profiles.size)
        assertEquals("deduced", read.profiles[3].nameSource)
        assertEquals("high", read.profiles[3].confidence)
        assertEquals(28, read.profiles[3].bindings)
        assertEquals(7, read.bindings.size)
        assertEquals("bool@touch", read.bindings[3].mode)
        assertEquals("right:menu", read.device[1].from)
        assertEquals(2, read.targets.size)
        assertEquals("leftappmenu", read.actions["a1"]!!.name)
        assertNull(ControllerReports.parseTables("action=x|kind=b\n"))
    }

    @Test
    fun `the summary says how the unnamed table was told, the free buttons and the shared one`() {
        val lines = ControllerReports.summary(tables, usage)
        val text = lines.joinToString("\n")
        assertTrue(text, text.contains("controllers, every table the game gave (controller-tables.txt): 4 profile(s), 7 binding(s), 5 action(s), nothing cut"))
        assertTrue(text, text.contains("/interaction_profiles/valve/frame_controller_valve: 28 binding(s), the runtime gave no name: taken for it by deduction (confidence high, from left/view/click); kept by the layer to be translated"))
        assertTrue(text, text.contains("/interaction_profiles/htc/vive_controller: 8 binding(s); runtime answer 0; handed_to_runtime"))
        // X and Y of a Pico 4's left controller reach nothing: the case of Red Matter.
        assertTrue(text, text.contains("controllers, buttons of this device that reach no action of the game (/interaction_profiles/bytedance/pico4_controller): left/x, left/y"))
        assertTrue(text, text.contains("controllers, the device's left/menu takes 2 controls of the game (their actions fire together): left:view, right:menu"))
        assertTrue(text, text.contains("controllers, left: the runtime has /interaction_profiles/bytedance/pico4_controller in use, the game is told /interaction_profiles/valve/frame_controller_valve"))
        assertTrue(text, text.contains("controllers, used during the run (controller-usage.txt, 283 s): 2 of 5 action(s) read moved away from rest: lefttriggeraxis x12, leftappmenu x3"))
        assertTrue(text, text.contains("controllers, read by the game and never answered by a control: rightriftbutton1over"))
        assertTrue(text, text.contains("controllers, actions the runtime binds to no control of this device: rightriftbutton1over"))
        assertTrue(text, text.contains("controllers, pose left-controller-grip-pose (left): active 812 of 815 answers, the runtime never gave it a valid place"))
        assertTrue(text, text.contains("controllers, in use over time: +6 left /interaction_profiles/bytedance/pico4_controller"))
    }

    @Test
    fun `a cut is said with what is missing`() {
        val cut = "v=1|profiles=3|sets=0|actions=50|bindings=3500|truncated=1\ntruncated=1|what=bindings|kept=3000|total=3500|cut=p2:500\n"
        val text = ControllerReports.summary(cut, "").joinToString("\n")
        assertTrue(text, text.contains("  CUT: bindings kept 3000 of 3500, left out by profile p2:500"))
        assertFalse(text, text.contains("nothing cut"))
    }

    @Test
    fun `nothing is said when the layer left neither file`() {
        assertTrue(ControllerReports.summary("", "").isEmpty())
    }

    @Test
    fun `free buttons come from the device's catalog`() {
        assertEquals(listOf("left/x", "left/y"), ControllerReports.freeButtons("/interaction_profiles/bytedance/pico4_controller",
            listOf("left/menu/click", "left/trigger/value", "left/squeeze/value", "left/thumbstick", "right/a/click", "right/b/click", "right/trigger/value", "right/squeeze/value", "right/thumbstick")))
        // A Neo 3 has a menu button on its right controller too.
        assertTrue(ControllerReports.freeButtons("/interaction_profiles/bytedance/pico_neo3_controller", emptyList()).contains("right/menu"))
        assertTrue(ControllerReports.freeButtons("/interaction_profiles/unknown/thing", emptyList()).isEmpty())
    }

    @Test
    fun `the diagnosis uses the new files and falls back on actions_txt from an older layer`() {
        val actions = "actions=1|shown=1\naction=lefttool|kind=b|reads=4|active=0|changes=0|first=-|last=-|max=-|game=-|device=-\n"
        val older = ReportDiagnosis.of(libraries = "", startLog = "", previousExit = "", dataAgeSeconds = null, actions = actions)
        assertTrue(older, older.contains("controls, read by the game and never active (no control of the device answers them): lefttool"))
        val newer = ReportDiagnosis.of(libraries = "", startLog = "", previousExit = "", dataAgeSeconds = null, actions = actions, controllerTables = tables, controllerUsage = usage)
        assertTrue(newer, newer.contains("controllers, every table the game gave (controller-tables.txt)"))
        assertTrue(newer, newer.contains("controllers, used during the run"))
        assertFalse(newer, newer.contains("controls, read by the game and never active"))
    }
}
