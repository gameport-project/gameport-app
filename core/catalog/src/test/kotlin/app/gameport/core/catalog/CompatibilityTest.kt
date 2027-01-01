package app.gameport.core.catalog

import app.gameport.core.model.DeviceModels
import org.junit.Assert.assertEquals
import org.junit.Test

class CompatibilityTest {
    private fun port(forms: List<String> = listOf("vr"), vararg compat: DeviceCompat) = PortManifest(
        schemaVersion = 1, id = "p", name = "P", category = "source-port", formFactors = forms, compat = compat.toList(),
        apk = ApkSpec(ApkSource("github-release", "o/r"), "*.apk"),
    )

    @Test
    fun `a headset sees the VR ports and a phone the flat ones`() {
        val vr = port(listOf("vr"), DeviceCompat("meta"))
        assertEquals(Compatibility.NOT_FOR_THIS_DEVICE, CompatibilityRules.assess(vr, platformId = null, model = "Pixel"))
        val flat = port(listOf("flat"))
        assertEquals(Compatibility.ANNOUNCED, CompatibilityRules.assess(flat, platformId = null, model = "Pixel"))
        assertEquals(Compatibility.NOT_FOR_THIS_DEVICE, CompatibilityRules.assess(flat, platformId = "meta", model = "Quest 3"))
    }

    @Test
    fun `another family is said so, and stays`() {
        val pico = port(compat = arrayOf(DeviceCompat("pico")))
        assertEquals(Compatibility.OTHER_FAMILY, CompatibilityRules.assess(pico, "meta", "Quest 3"))
    }

    @Test
    fun `a model that is listed is announced or verified, one that is not is said so`() {
        val announced = port(compat = arrayOf(DeviceCompat("meta", listOf("Quest 2", "Quest 3"))))
        assertEquals(Compatibility.ANNOUNCED, CompatibilityRules.assess(announced, "meta", "Quest 3"))
        assertEquals(Compatibility.MODEL_NOT_LISTED, CompatibilityRules.assess(announced, "meta", "Quest 3S"))
        val verified = port(compat = arrayOf(DeviceCompat("meta", listOf("Quest 3"), "verified", "2026-10-06")))
        assertEquals(Compatibility.VERIFIED, CompatibilityRules.assess(verified, "meta", "Quest 3"))
    }

    @Test
    fun `a model name is compared without case or spaces, and Quest 3 is not Quest 3S`() {
        val p = port(compat = arrayOf(DeviceCompat("meta", listOf("quest 3"))))
        assertEquals(Compatibility.ANNOUNCED, CompatibilityRules.assess(p, "meta", "Quest  3"))
        assertEquals(Compatibility.MODEL_NOT_LISTED, CompatibilityRules.assess(p, "meta", "Quest 3S"))
    }

    @Test
    fun `a Quest that calls itself the first one is the model its codename says`() {
        val p = port(compat = arrayOf(DeviceCompat("meta", listOf("Quest 2", "Quest 3"))))
        assertEquals(Compatibility.ANNOUNCED, CompatibilityRules.assess(p, "meta", DeviceModels.of("Quest", "eureka")))
        val first = port(compat = arrayOf(DeviceCompat("meta", listOf("Quest"))))
        assertEquals(Compatibility.MODEL_NOT_LISTED, CompatibilityRules.assess(first, "meta", DeviceModels.of("Quest", "eureka")))
    }

    @Test
    fun `an entry for every OpenXR headset covers a Quest too`() {
        val p = port(compat = arrayOf(DeviceCompat("openxr")))
        assertEquals(Compatibility.ANNOUNCED, CompatibilityRules.assess(p, "meta", "Quest 3"))
        assertEquals(Compatibility.ANNOUNCED, CompatibilityRules.assess(p, "pico", "Pico 4"))
    }

    @Test
    fun `the surest ports come first those of another family last, and the other kind of device left out`() {
        val ports = listOf(
            port(compat = arrayOf(DeviceCompat("meta", listOf("Quest 3"), "verified", "2026-10-06"))).copy(id = "v", name = "Verified"),
            port(compat = arrayOf(DeviceCompat("meta"))).copy(id = "a", name = "Announced"),
            port(compat = arrayOf(DeviceCompat("meta", listOf("Quest 2")))).copy(id = "m", name = "Model"),
            port(compat = arrayOf(DeviceCompat("pico"))).copy(id = "x", name = "Other"),
            port(compat = arrayOf(DeviceCompat("meta"))).copy(id = "f", name = "Flat", formFactors = listOf("flat")),
        )
        val shown = CatalogLoad(ports, emptyList()).forDevice("meta", "Quest 3")
        assertEquals(listOf("v", "a", "m", "x"), shown.map { it.manifest.id })
    }
}
