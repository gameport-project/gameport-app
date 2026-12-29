package app.gameport.core.patch

import app.gameport.core.patch.patches.UnrealTouchSticksPatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnrealTouchSticksPatchTest {
    @Test
    fun addsTheSwitchAfterTheProject() {
        assertEquals("-project=a.uproject -joystick", UnrealTouchSticksPatch.withSwitch("-project=a.uproject\n"))
        assertEquals("-joystick", UnrealTouchSticksPatch.withSwitch(""))
    }

    @Test
    fun aLineThatHasItIsLeftAlone() {
        assertNull(UnrealTouchSticksPatch.withSwitch("-project=a.uproject -JoyStick"))
    }
}
