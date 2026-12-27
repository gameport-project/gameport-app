package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SamsungKindTest {
    @Test
    fun `the verdict and the lines of a Samsung headset are its own`() {
        val counts = CompatSummary.parse(
            """{"v":1,"games":[{"appId":1,"works":2,"fails":3,"devices":{"samsung":{"works":2,"fails":0,"models":{"SM-I610":{"works":2,"name":"Samsung Galaxy XR"}}},"quest":{"works":0,"fails":3}}}]}""",
        )!!.of(1)!!
        val verdict = CompatRules.ofDevice(counts, "samsung", "SM-I610")!!
        assertEquals(CompatScope.MODEL, verdict.scope)
        assertEquals(CompatLevel.WORKS, verdict.level)
        assertEquals(CompatLevel.WORKS, CompatRules.of(counts, "samsung")!!.level)
        assertEquals(listOf("samsung"), CompatRows.of(null, counts, "samsung", "SM-I610").filter { it.mine }.map { it.kind })
    }

    @Test
    fun `answers still kept under other count for every device until the relay moves them`() {
        val counts = CompatSummary.parse("""{"v":1,"games":[{"appId":1,"works":2,"fails":0,"devices":{"other":{"works":2,"fails":0}}}]}""")!!.of(1)!!
        assertNull(CompatRules.of(counts, "samsung"))
        val verdict = CompatRules.ofDevice(counts, "samsung", "SM-I610")!!
        assertEquals(CompatScope.ALL, verdict.scope)
        assertEquals(listOf("other"), verdict.kinds)
    }

    @Test
    fun `a kind this version does not know is read without harm`() {
        val counts = CompatSummary.parse("""{"v":1,"games":[{"appId":1,"works":1,"fails":0,"devices":{"newkind":{"works":1,"fails":0}},"later":true}]}""")!!.of(1)!!
        assertEquals(listOf("newkind"), CompatRules.ofDevice(counts, "quest", "Quest 3")!!.kinds)
        assertEquals(listOf("newkind"), CompatRows.of(null, counts, "quest", "Quest 3").map { it.kind })
        val reports = CompatReports.parse("""{"v":1,"appId":1,"reports":[{"device":"newkind","verdict":"works","n":1}],"turns":{"newkind":{"stillIn":"1.0"}}}""")!!
        assertFalse(CompatRows.of(reports.reports, null, "samsung", "SM-I610").single().mine)
    }

    @Test
    fun `a rule limited to Samsung holds there only`() {
        val samsung = setOf("samsung", "SM-I610")
        assertTrue(heldOnDevice(listOf("samsung"), emptyList(), samsung))
        assertTrue(heldOnDevice(listOf("Samsung Galaxy XR"), listOf("SM-I610"), samsung))
        assertTrue(heldOnDevice(emptyList(), emptyList(), samsung))
        assertFalse(heldOnDevice(listOf("quest", "pico"), emptyList(), samsung))
        assertFalse(heldOnDevice(listOf("samsung"), emptyList(), setOf("phone", "SM-S928B")))
    }

    @Test
    fun onlyASamsungHeadsetTakesTheQuestControllers() {
        assertEquals("meta", ControllerFamily.of("openxr", "samsung"))
        assertEquals("openxr", ControllerFamily.of("openxr", "other"))
        assertEquals("pico", ControllerFamily.of("pico", "pico"))
        assertEquals(null, ControllerFamily.of(null, "phone"))
    }
}
