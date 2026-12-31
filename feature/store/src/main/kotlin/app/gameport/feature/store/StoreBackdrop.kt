package app.gameport.feature.store

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.ArtSlot

/** The picture of [app] behind the page, the weaker [strength] is the darker and blurrier, as on the home. */
@Composable
internal fun ArtBackdrop(app: AndroidApp?, strength: Int) {
    val dim = ((100 - strength) / 50f).coerceAtLeast(0.1f)
    val blur = (((50 - strength).coerceAtLeast(0)) * 0.4f).dp
    Crossfade(targetState = app, label = "store-backdrop", modifier = Modifier.fillMaxSize()) { shown ->
        if (shown != null) {
            GameImage(
                art = shown.art(ArtSlot.BANNER, ArtSlot.HEADER, ArtSlot.COVER),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().blur(blur),
            )
        }
    }
    val base = MaterialTheme.colorScheme.scrim
    fun shade(alpha: Float) = base.copy(alpha = (alpha * dim).coerceIn(0f, 1f))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to shade(0.8f), 0.45f to shade(0.4f), 1f to shade(0.95f))))
}
