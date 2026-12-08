package app.gameport.core.model

import app.gameport.core.model.vr.MetaQuestPlatform
import app.gameport.core.model.vr.PicoPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsNameTest {
    @Test
    fun `a Pico says its version in the display string, a Quest in its own property`() {
        assertEquals("5.15.7", PicoPlatform.osVersionName(null, "5.15.7"))
        assertEquals("5.9.9.0", PicoPlatform.osVersionName(null, "5.9.9.0"))
        assertNull(PicoPlatform.osVersionName(null, "UP1A.231005.007.A1"))
        assertEquals("2.10", MetaQuestPlatform.osVersionName("2.10", "UP1A.231005.007.A1"))
        assertNull(MetaQuestPlatform.osVersionName("", "UP1A.231005.007.A1"))
        assertNull(MetaQuestPlatform.osVersionName(null, "UP1A.231005.007.A1"))
    }
}
