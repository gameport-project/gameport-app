package app.gameport.core.model

import app.gameport.core.model.vr.MetaQuestPlatform
import app.gameport.core.model.vr.PicoPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuDriverTest {
    private val run = RunChoices(appId = 1, packageName = "a.game", pid = 3, at = 0, gpuAsked = GpuDrivers.TURNIP_26_3_R9.id)

    @Test
    fun `a driver is proposed where one is picked for the device`() {
        assertEquals(GpuDrivers.TURNIP_26_3_R9, GpuDrivers.suggested(PicoPlatform.id, "A9210", "sparrow"))
        assertNull(GpuDrivers.suggested(PicoPlatform.id, "Pico 4", "pheonix"))
        assertNull(GpuDrivers.suggested(PicoPlatform.id, "Pico Neo 3", "A7H10"))
        assertNull(GpuDrivers.suggested(MetaQuestPlatform.id, "Quest 2", "hollywood"))
        assertNull(GpuDrivers.suggested(MetaQuestPlatform.id, "Quest 3", "eureka"))
        assertNull(GpuDrivers.suggested(null, "A9210", "sparrow"))
    }

    @Test
    fun `a report says the driver the game rendered with`() {
        assertEquals("", run.gpuInUse)
        val used = run.withGpu("chosen=1\nname=Turnip Adreno (TM) 740v3\nversion=26.3.0\n")
        assertEquals(GpuDrivers.TURNIP_26_3_R9.id, used.gpuInUse)
        assertEquals("26.3.0", used.gpuVersion)
        assertEquals("device", run.withGpu("chosen=0\nversion=512.772.0").gpuInUse)
        assertEquals("device", run.copy(gpuReverted = true).gpuInUse)
        assertEquals(run, run.withGpu(""))
    }

    @Test
    fun `the answer carries the driver`() {
        val context = run.withGpu("chosen=1\nversion=26.3.0").context(10)
        val json = context.toJson().toString()
        assertTrue(json, json.contains("\"drv\":\"turnip-26.3.0-r9\"") && json.contains("\"drvv\":\"26.3.0\"") && json.contains("\"drvs\""))
    }
}
