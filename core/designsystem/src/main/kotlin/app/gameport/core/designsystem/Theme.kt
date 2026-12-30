package app.gameport.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The writing of the interface, and the dark writing on a light fill. */
val Ink = Color(0xFFEEF1FA)
val InkMuted = Color(0xFFC3CBD8)
val InkOnLight = Color(0xFF14192A)

private val GamePortColors = darkColorScheme(
    primary = Color(0xFFF5F5F7),
    onPrimary = InkOnLight,
    // The screens are see-through: the gradient behind them (see GamePortTheme) is the background.
    background = Color.Transparent,
    onBackground = Ink,
    surface = Color(0xFF171C22),
    onSurface = Ink,
    surfaceVariant = Color(0xFF222932),
    onSurfaceVariant = InkMuted,
    outline = Color.White.copy(alpha = 0.28f),
    outlineVariant = Color.White.copy(alpha = 0.14f),
)

/** How see-through the glass of the interface is, in percent, when nothing says otherwise. */
const val DEFAULT_GLASS_TRANSPARENCY = 50

/** [accent] colours the buttons, switches and highlights; the text on it is dark or white, whichever reads better. */
@Composable
fun GamePortTheme(
    accent: Color = GamePortColors.primary,
    gradientStart: Color = BackdropStart,
    gradientEnd: Color = BackdropEnd,
    glassTransparency: Int = DEFAULT_GLASS_TRANSPARENCY,
    content: @Composable () -> Unit,
) {
    val colors = GamePortColors.copy(primary = accent, onPrimary = if (accent.luminance() > 0.5f) InkOnLight else Color.White)
    MaterialTheme(colorScheme = colors, typography = GamePortTypography) {
        CompositionLocalProvider(
            LocalBackdropColors provides (gradientStart to gradientEnd),
            LocalGlassTransparency provides glassTransparency,
            // Material's own is black until a Surface says otherwise.
            LocalContentColor provides Ink,
        ) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(gradientStart, gradientEnd)))) {
                content()
            }
        }
    }
}

/** The two colours of the gradient behind the pages, as the player chose them. */
val LocalBackdropColors = compositionLocalOf { BackdropStart to BackdropEnd }

/** See [GamePortTheme]. Read by the glass surfaces. */
val LocalGlassTransparency = compositionLocalOf { DEFAULT_GLASS_TRANSPARENCY }

// The slate-to-blue backdrop every page sits on, the same one games without artwork show.
val BackdropStart = Color(0xFF222932)
val BackdropEnd = Color(0xFF3C4C7A)

private val GamePortTypography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        // Buttons read as labels rather than as stock Android: a little heavier.
        labelLarge = base.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    )
}
