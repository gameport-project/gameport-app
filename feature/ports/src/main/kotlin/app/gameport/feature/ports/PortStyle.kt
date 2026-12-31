package app.gameport.feature.ports

import androidx.compose.ui.graphics.Color
import app.gameport.core.catalog.SourcePlatform

/**
 * The colors of the ports: green for what is checked or in place, amber for what needs a look, and one for each brand a game file comes from (the window that tells of the ports).
 */
internal object PortColors {
    val Verified = Color(0xFF66BB6A)
    val Warning = Color(0xFFFF9800)
    val Source = Color(0xFF4DB6AC)
    val Nintendo = Color(0xFFFF4B4B)
    val PlayStation = Color(0xFF4C8DFF)
    val Xbox = Color(0xFF7BC96F)
    val Pc = Color(0xFFB0BEC5)
    val Meta = Color(0xFF4FC3F7)
    val Pico = Color(0xFFF06292)
    val OpenXr = Color(0xFFB39DDB)
}

/** The color of the brand a platform belongs to. */
internal fun sourceColor(platform: String): Color = when (platform) {
    SourcePlatform.N64, SourcePlatform.GAMECUBE, SourcePlatform.WII, SourcePlatform.SWITCH, SourcePlatform.N3DS, SourcePlatform.GBA -> PortColors.Nintendo
    SourcePlatform.PS1, SourcePlatform.PS2, SourcePlatform.PS3, SourcePlatform.PS4, SourcePlatform.PS5, SourcePlatform.PSP -> PortColors.PlayStation
    SourcePlatform.XBOX, SourcePlatform.XBOX_360 -> PortColors.Xbox
    else -> PortColors.Pc
}

internal fun brandName(family: String): Int = when (family) {
    "meta" -> R.string.family_meta
    "pico" -> R.string.family_pico
    else -> R.string.family_openxr
}
