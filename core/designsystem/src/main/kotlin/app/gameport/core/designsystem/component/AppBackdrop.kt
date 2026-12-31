package app.gameport.core.designsystem.component

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.LocalBackdropArtwork
import app.gameport.core.model.Art

/**
 * The picture of a game behind the whole window: blurred, a little richer in colour, under a dark veil. Never sharp. Nothing is drawn when the player chose the colours alone,
 * which the theme paints under it. The player's intensity makes the veil lighter or darker than the design's (at 50).
 */
@Composable
fun AppBackdrop(art: Art?, modifier: Modifier = Modifier) {
    val settings = LocalBackdropArtwork.current
    if (!settings.shown || art == null || art.candidates.isEmpty()) return
    // Below Android 12 there is no blur effect: a picture decoded very small and stretched is soft enough.
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val saturation = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(SATURATION) })
    Box(modifier.fillMaxSize().clipToBounds()) {
        Crossfade(targetState = art, label = "backdrop", modifier = Modifier.fillMaxSize()) { shown ->
            GameImage(
                art = shown,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = SCALE; scaleY = SCALE }.blur(BLUR),
                decodeSize = if (canBlur) DECODE else DECODE_WITHOUT_BLUR,
                colorFilter = saturation,
            )
        }
        val dim = ((100 - settings.strength) / 50f).coerceIn(0.2f, 2f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Veil.copy(alpha = VEIL_TOP * dim), Veil.copy(alpha = (VEIL_BOTTOM * dim).coerceAtMost(1f))))))
    }
}

private val Veil = Color(0xFF0A0A10)
private const val VEIL_TOP = 0.42f
private const val VEIL_BOTTOM = 0.62f
private val BLUR = 56.dp
private const val SCALE = 1.3f
private const val SATURATION = 1.3f
private const val DECODE = 240
private const val DECODE_WITHOUT_BLUR = 40
