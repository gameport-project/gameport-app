package app.gameport.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import app.gameport.core.model.AccentPresets
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val GamePortColors = darkColorScheme(
    primary = Color(0xFFF1F2F6),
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
const val DEFAULT_GLASS_TRANSPARENCY = app.gameport.core.model.DisplaySettings.DEFAULT_GLASS_TRANSPARENCY

/** [accent] colours the buttons, switches and highlights; the text on it is dark or white, whichever reads better. */
@Composable
fun GamePortTheme(
    accent: Color = GamePortColors.primary,
    gradientStart: Color = BackdropStart,
    gradientEnd: Color = BackdropEnd,
    glassTransparency: Int = DEFAULT_GLASS_TRANSPARENCY,
    /** The picture of a game behind the pages, or the colours alone, and how clear it is (50: the look of the design). */
    artwork: Boolean = true,
    artworkStrength: Int = 50,
    /** How a cover stands out while it is pointed at, as the player chose. */
    hoverAnimation: app.gameport.core.model.HoverAnimation = app.gameport.core.model.HoverAnimation.FULL,
    content: @Composable () -> Unit,
) {
    val colors = GamePortColors.copy(primary = accent, onPrimary = inkOn(accent))
    MaterialTheme(colorScheme = colors, typography = GamePortTypography) {
        CompositionLocalProvider(
            LocalBackdropColors provides (gradientStart to gradientEnd),
            LocalGlassTransparency provides glassTransparency,
            LocalBackdropArtwork provides BackdropArtwork(artwork, artworkStrength),
            LocalHoverAnimation provides hoverAnimation,
            // Material's own is black until a Surface says otherwise.
            LocalContentColor provides Ink,
        ) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(gradientStart, gradientEnd)))) {
                content()
            }
        }
    }
}

/** The text on [accent]: the one paired with an offered colour, else dark or white, whichever reads better. */
fun inkOn(accent: Color): Color =
    AccentPresets.inkOf(accent.toArgb().toLong() and 0xFFFFFFFF)?.let(::Color) ?: if (accent.luminance() > 0.5f) InkOnLight else Color.White

val LocalHoverAnimation = compositionLocalOf { app.gameport.core.model.HoverAnimation.FULL }

/** The two colours of the gradient behind the pages, as the player chose them. */
val LocalBackdropColors = compositionLocalOf { BackdropStart to BackdropEnd }

/** How the picture behind the pages is shown: see [GamePortTheme]. */
data class BackdropArtwork(val shown: Boolean = true, val strength: Int = 50)

val LocalBackdropArtwork = compositionLocalOf { BackdropArtwork() }

/** See [GamePortTheme]. Read by the glass surfaces. */
val LocalGlassTransparency = compositionLocalOf { DEFAULT_GLASS_TRANSPARENCY }

// The slate-to-blue backdrop every page sits on, the same one games without artwork show.
val BackdropStart = Color(0xFF222932)
val BackdropEnd = Color(0xFF3C4C7A)

// No added space between the letters of the texts, the titles and the labels, as on the mockup: stock Material spreads the small ones.
private val GamePortTypography = Typography().let { base ->
    fun TextStyle.close() = copy(letterSpacing = 0.sp)
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.close(), titleMedium = base.titleMedium.close(), titleSmall = base.titleSmall.close(),
        bodyLarge = base.bodyLarge.close(), bodyMedium = base.bodyMedium.close(), bodySmall = base.bodySmall.close(),
        // Buttons read as labels rather than as stock Android: a little heavier.
        labelLarge = base.labelLarge.close().copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.close(), labelSmall = base.labelSmall.close(),
    )
}
