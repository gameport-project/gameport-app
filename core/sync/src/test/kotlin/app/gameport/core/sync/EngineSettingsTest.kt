package app.gameport.core.sync

import app.gameport.core.model.GameEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class EngineSettingsTest {
    @Test
    fun `the boot config keeps its settings and drops blank lines and comments`() {
        val text = "gfx-enable-gfx-jobs=1\n\n# a comment\n  xr-mvpvv-enabled=2  \nnot a setting\r\nbuild-guid=abc\n"
        assertEquals(listOf("gfx-enable-gfx-jobs=1", "xr-mvpvv-enabled=2", "build-guid=abc"), EngineSettings.bootConfig(text))
    }

    @Test
    fun `a huge file is bounded in lines and in line length`() {
        val many = (1..500).joinToString("\n") { "k$it=v" }
        assertEquals(80, EngineSettings.bootConfig(many).size)
        assertEquals(160, EngineSettings.bootConfig("k=" + "x".repeat(1000)).single().length)
    }

    @Test
    fun `the text says the engine, its version and the settings`() {
        assertEquals("engine: Unity 6000.3.12f1\nboot.config:\n  a=1\n", EngineSettings.text(GameEngine("unity", "6000.3.12f1"), listOf("a=1")))
        assertEquals("engine: Unreal 5.8.4\nboot.config: none\n", EngineSettings.text(GameEngine("unreal", "5.8.4"), emptyList()))
        assertEquals("engine: Godot (version not found)\nboot.config: none\n", EngineSettings.text(GameEngine("godot"), emptyList()))
        assertEquals("engine: not recognised (no sign of a known engine in the APK)\nboot.config: none\n", EngineSettings.text(null, emptyList()))
    }
}
