package app.gameport.core.sync

import app.gameport.core.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseTrimmerTest {
    private val maps = """
        /data/app/~~x==/com.example.game-y==/lib/arm64/libil2cpp.so
        /data/app/~~x==/com.example.game-y==/lib/arm64/libgameport_hook.so
        /data/app/~~x==/com.example.game-y==/base.apk
        /system/fonts/Roboto.ttf
        /system/lib64/libc.so
        /system/lib64/libcutils.so
        /vendor/lib64/hw/gralloc.so
        /vendor/lib64/libopenxr_runtime.so
        /apex/com.android.art/lib64/libart.so
        /data/dalvik-cache/arm64/base.apk@classes.dex
    """.trimIndent()

    @Test
    fun `system and data noise is counted, the interesting libraries stay`() {
        val out = NoiseTrimmer.loadedLibraries(maps)
        assertTrue(out, out.contains("libil2cpp.so"))
        assertTrue(out, out.contains("libgameport_hook.so"))
        assertTrue(out, out.contains("/vendor/lib64/libopenxr_runtime.so"))
        assertFalse(out, out.contains("Roboto"))
        assertFalse(out, out.contains("libcutils"))
        assertTrue(out, out.contains("left out as standard system or data files"))
        assertTrue(out, out.contains("3 in /system"))
    }

    @Test
    fun `a placeholder text is left as it is`() {
        assertEquals("(the game has not handed it over yet)", NoiseTrimmer.loadedLibraries("(the game has not handed it over yet)"))
    }

    @Test
    fun `features are one line without their prefix`() {
        assertEquals("oculus.hardware.standalone_vr, vr.headtracking", NoiseTrimmer.featuresLine(listOf("android.hardware.vr.headtracking", "android.hardware.oculus.hardware.standalone_vr")))
    }

    @Test
    fun `threads are sent when nothing is ticked or the game closes or hangs`() {
        assertTrue(NoiseTrimmer.wantsThreads(emptySet(), ""))
        assertTrue(NoiseTrimmer.wantsThreads(setOf(Symptom.CLOSES), ""))
        assertTrue(NoiseTrimmer.wantsThreads(setOf(Symptom.STUCK_LOADING, Symptom.SLOW), ""))
    }

    @Test
    fun `threads are left out for a look, a sound or a control, unless the run ended badly`() {
        assertFalse(NoiseTrimmer.wantsThreads(setOf(Symptom.NO_SOUND), "time=1 pid=2 reason=EXIT_SELF status=0"))
        assertTrue(NoiseTrimmer.wantsThreads(setOf(Symptom.NO_SOUND), "time=1 pid=2 reason=ANR status=0"))
    }
}

class OwnLogRedactionTest {
    @Test
    fun `the game's own log goes through the redaction`() {
        val log = "Login ok for someone@example.com ticket=0123456789abcdef0123 at 192.168.1.20\nsteam id 76561198000000000 Player Name joined"
        val clean = ReportRedactor.clean(log, listOf("Player Name"))
        assertFalse(clean, clean.contains("someone@example.com"))
        assertFalse(clean, clean.contains("0123456789abcdef0123"))
        assertFalse(clean, clean.contains("192.168.1.20"))
        assertFalse(clean, clean.contains("76561198000000000"))
        assertFalse(clean, clean.contains("Player Name"))
    }

    @Test
    fun `a ticket event line holds no ticket and stays readable`() {
        val line = "kind=web request=7 identity=my-service tookMs=120 answer=ok bytes=234 sinceLastMs=30000 sameAsLast=no"
        assertEquals(line, ReportRedactor.clean(line))
    }
}
