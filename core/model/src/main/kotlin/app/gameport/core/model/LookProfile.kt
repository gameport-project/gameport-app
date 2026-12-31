package app.gameport.core.model

/** A named look kept on the device: what stands behind the pages, how see-through the glass is and the accent colour. */
data class LookProfile(
    val name: String,
    /** True: the glass lets the artwork of a game show through; false: the gradient stands behind the pages. */
    val artwork: Boolean,
    val gradientStart: Long,
    val gradientEnd: Long,
    val glassTransparency: Int,
    val accent: Long,
) {
    fun applyTo(display: DisplaySettings): DisplaySettings = display.copy(
        profile = name, backdrop = artwork, gradientStart = gradientStart, gradientEnd = gradientEnd, glassTransparency = glassTransparency, accent = accent,
    )

    companion object {
        /** The look of the app as it comes: always there, never saved over nor deleted. */
        const val DEFAULT = "default"

        /** The two other looks a device starts with; they are shown under translated names. */
        const val CLEAR_GLASS = "clear-glass"
        const val NIGHT = "night"

        private const val SEPARATOR = '|'

        val default = LookProfile(DEFAULT, true, BackdropPresets.DEFAULT_START, BackdropPresets.DEFAULT_END, DisplaySettings.DEFAULT_GLASS_TRANSPARENCY, AccentPresets.DEFAULT)

        val starting: List<LookProfile> = listOf(
            LookProfile(CLEAR_GLASS, true, BackdropPresets.DEFAULT_START, BackdropPresets.DEFAULT_END, 90, 0xFF00ACC1),
            LookProfile(NIGHT, false, 0xFF0B0F1A, 0xFF1B2A4A, 30, 0xFF1E88E5),
        )

        /** The look of [display], under [name]. */
        fun of(name: String, display: DisplaySettings) =
            LookProfile(clean(name), display.backdrop, display.gradientStart, display.gradientEnd, display.glassTransparency, display.accent)

        /** A name as it can be kept: without what separates the fields and the profiles. */
        fun clean(name: String): String = name.filter { it != SEPARATOR && it != '\n' }.trim().take(30)

        fun encode(profiles: List<LookProfile>): String = profiles.joinToString("\n") {
            listOf(it.name, it.artwork, it.gradientStart, it.gradientEnd, it.glassTransparency, it.accent).joinToString(SEPARATOR.toString())
        }

        /** What [encode] wrote; a line that cannot be read is left out. */
        fun decode(text: String): List<LookProfile> = text.split('\n').mapNotNull { line ->
            val f = line.split(SEPARATOR)
            if (f.size != 6 || f[0].isBlank()) return@mapNotNull null
            LookProfile(
                f[0], f[1].toBoolean(), f[2].toLongOrNull() ?: return@mapNotNull null, f[3].toLongOrNull() ?: return@mapNotNull null,
                f[4].toIntOrNull()?.coerceIn(0, 100) ?: return@mapNotNull null, f[5].toLongOrNull() ?: return@mapNotNull null,
            )
        }
    }
}
