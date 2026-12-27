package app.gameport.core.sync

import app.gameport.core.model.GameEngine

/**
 * What a report says of the game's engine settings, read from the game's APK so it can be compared with other games without the game itself: the engine, and for Unity the
 * text of its `boot.config` (the settings the player reads before anything else, among them the graphics threading and the XR options). Nothing in it is about the player.
 */
internal object EngineSettings {
    const val BOOT_CONFIG = "assets/bin/Data/boot.config"

    /** The most of the boot.config that is kept. */
    const val MAX_CONFIG_BYTES = 16 * 1024
    private const val MAX_LINES = 80
    private const val MAX_LINE = 160

    /** The settings of a boot.config as `name=value` lines: blank lines and anything that is not a setting left out, the number and the length of the lines bounded. */
    fun bootConfig(text: String): List<String> = text.lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && it.contains('=') && !it.startsWith("#") }
        .map { it.take(MAX_LINE) }
        .take(MAX_LINES)
        .toList()

    /** The report's text: the engine, its version, and the settings. */
    fun text(engine: GameEngine?, settings: List<String>): String = buildString {
        when {
            engine == null -> appendLine("engine: not recognised (no sign of a known engine in the APK)")
            engine.version != null -> appendLine("engine: ${engine.label} ${engine.version}")
            else -> appendLine("engine: ${engine.label} (version not found)")
        }
        if (settings.isEmpty()) {
            appendLine("boot.config: none")
        } else {
            appendLine("boot.config:")
            settings.forEach { appendLine("  $it") }
        }
    }
}
