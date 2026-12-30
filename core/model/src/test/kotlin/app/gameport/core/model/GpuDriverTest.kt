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

    private val turnip = GpuDrivers.TURNIP_26_3_R9
    private fun auto(rules: Map<String, String> = emptyMap(), platform: String? = PicoPlatform.id, model: String = "A9210", failed: String = "") =
        GpuDrivers.automatic(rules, platform, model, "sparrow".takeIf { model == "A9210" }.orEmpty(), failed)

    @Test
    fun `without a rule the device keeps its own driver`() {
        assertNull(auto())
        assertNull(auto(platform = MetaQuestPlatform.id, model = "Quest 3"))
    }

    @Test
    fun `the Pico 4 Ultra rule holds for every model number of that headset`() {
        val rules = mapOf("A9210" to turnip.id)
        assertEquals(turnip, GpuDrivers.automatic(rules, PicoPlatform.id, "A92Y0", "PICO 4 Ultra"))
        assertNull(GpuDrivers.automatic(rules, PicoPlatform.id, "A8110", "PICO 4"))
    }

    @Test
    fun `a model rule comes before a family rule`() {
        assertNull(auto(mapOf("a9210" to "device", "pico" to turnip.id)))
        assertEquals(turnip, auto(mapOf("A9210" to turnip.id, "pico" to "device")))
        assertEquals(turnip, auto(mapOf("meta" to turnip.id), platform = MetaQuestPlatform.id, model = "Quest 3"))
        assertNull(auto(mapOf("pico" to turnip.id), platform = null))
    }

    @Test
    fun `an unknown driver is passed over and a failed one is not taken again`() {
        assertEquals(turnip, auto(mapOf("A9210" to "turnip-99", "pico" to turnip.id)))
        assertNull(auto(mapOf("pico" to "turnip-99")))
        assertNull(auto(mapOf("pico" to turnip.id), failed = turnip.id))
    }

    @Test
    fun `the player's choice wins over the rules`() {
        fun resolve(choice: String, rules: Map<String, String> = emptyMap()) = GpuDrivers.resolve(choice, "", rules, PicoPlatform.id, "A9210", "sparrow")
        assertEquals(turnip, resolve(GpuDrivers.AUTOMATIC, mapOf("pico" to turnip.id)))
        assertNull(resolve(GpuDrivers.DEVICE))
        assertEquals(turnip, resolve(turnip.id, mapOf("pico" to "device")))
    }

    @Test
    fun `the answer says the driver asked for only as far as the player chose it`() {
        assertNull(run.copy(gpuChoice = "").context(10).toJson()["drvs"])
        assertEquals("\"device\"", run.copy(gpuAsked = "", gpuChoice = "device").context(10).toJson()["drvs"].toString())
    }

    @Test
    fun `the list carries the rules of a game`() {
        val list = GameDefaultsList.fromRelay("""{"v":1,"games":{"10":{"gpu_driver":"A9210=turnip-26.3.0-r9;meta=device"},"11":{"gpu_driver":"nonsense"}}}""")!!
        assertEquals(mapOf(10 to mapOf("A9210" to turnip.id, "meta" to "device")), list.gpuDrivers)
    }

    @Test
    fun `a failure sent with the time of the update is about the current choice`() {
        val settings = GameSettings()
        val key = settings.gpuDriverKey("turnip")
        assertTrue(settings.isGpuDriverKey("turnip", "$key@123456"))
        assertTrue(settings.isGpuDriverKey("turnip", key))
        assertTrue(!settings.isGpuDriverKey("turnip", "${key}9@123456"))
        assertTrue(!settings.isGpuDriverKey("", ""))
    }
}
