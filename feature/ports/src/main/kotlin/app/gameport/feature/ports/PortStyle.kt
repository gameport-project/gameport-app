package app.gameport.feature.ports

import app.gameport.core.catalog.Compatibility
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.SourcePlatform
import app.gameport.core.designsystem.component.GlassChip

/**
 * The colors of the store, each meaning one thing, so a color is never read two ways:
 * - green: checked on this device; amber: something to look at; no color: announced by the author;
 * - where the files come from takes the color of the brand of that platform (red for Nintendo, blue for PlayStation, slate for PC);
 * - a color per brand of headset (Meta, Pico, any OpenXR headset), used only for the brands.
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

internal fun brandColor(family: String): Color = when (family) {
    "meta" -> PortColors.Meta
    "pico" -> PortColors.Pico
    else -> PortColors.OpenXr
}

internal fun brandName(family: String): Int = when (family) {
    "meta" -> R.string.family_meta
    "pico" -> R.string.family_pico
    else -> R.string.family_openxr
}

/** The color of the brand a platform belongs to. */
internal fun sourceColor(platform: String): Color = when (platform) {
    SourcePlatform.N64, SourcePlatform.GAMECUBE, SourcePlatform.WII, SourcePlatform.SWITCH, SourcePlatform.N3DS, SourcePlatform.GBA -> PortColors.Nintendo
    SourcePlatform.PS1, SourcePlatform.PS2, SourcePlatform.PS3, SourcePlatform.PS4, SourcePlatform.PS5, SourcePlatform.PSP -> PortColors.PlayStation
    SourcePlatform.XBOX, SourcePlatform.XBOX_360 -> PortColors.Xbox
    else -> PortColors.Pc
}

/** Where the files come from, in the color of the brand of that platform. */
@Composable
internal fun SourceChip(platform: String) {
    val color = sourceColor(platform)
    GlassChip(platformName(platform), accent = color, contentColor = color)
}

/** A brand of headset, in its own color. */
@Composable
internal fun BrandChip(family: String) {
    val color = brandColor(family)
    GlassChip(stringResource(brandName(family)), accent = color, contentColor = color)
}

/** A small label laid over a cover: dark, so it reads on any picture. */
@Composable
internal fun CoverTag(text: String, color: Color = Color.White) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        modifier = Modifier.background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** How sure it is that the port runs on this device. */
@Composable
internal fun CompatibilityChip(compatibility: Compatibility) {
    when (compatibility) {
        Compatibility.VERIFIED -> GlassChip(
            stringResource(R.string.compat_verified), contentColor = PortColors.Verified, accent = PortColors.Verified,
            leading = { Icon(Icons.Filled.Check, contentDescription = null, tint = PortColors.Verified, modifier = Modifier.size(16.dp)) },
        )
        Compatibility.ANNOUNCED -> GlassChip(stringResource(R.string.compat_announced))
        Compatibility.MODEL_NOT_LISTED -> GlassChip(
            stringResource(R.string.compat_model_not_listed), contentColor = PortColors.Warning, accent = PortColors.Warning,
            leading = { Icon(Icons.Filled.Warning, contentDescription = null, tint = PortColors.Warning, modifier = Modifier.size(16.dp)) },
        )
        Compatibility.NOT_FOR_THIS_DEVICE -> Unit
    }
}
