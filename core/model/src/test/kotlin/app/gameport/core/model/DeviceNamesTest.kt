package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceNamesTest {
    @Test
    fun `a known model code is shown under its sold name`() {
        assertEquals("Samsung Galaxy XR", DeviceNames.of("samsung", "SM-I610"))
    }

    @Test
    fun `an unknown one is shown with its maker, said once`() {
        assertEquals("Htc Vive Focus", DeviceNames.of("htc", "Vive Focus"))
        assertEquals("Lynx R1", DeviceNames.of("lynx", "Lynx R1"))
    }
}
