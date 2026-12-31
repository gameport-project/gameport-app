package app.gameport.core.designsystem.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** A row that scrolls sideways and fades at an edge where more follows, so a row cut there does not look complete. */
fun Modifier.horizontalScrollWithFade(state: ScrollState): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val width = FADE.toPx()
        if (state.value > 0) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, width), size = size.copy(width = width), blendMode = BlendMode.DstIn)
        if (state.value < state.maxValue) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - width, size.width),
                topLeft = androidx.compose.ui.geometry.Offset(size.width - width, 0f),
                size = size.copy(width = width),
                blendMode = BlendMode.DstIn,
            )
        }
    }
    .horizontalScroll(state)

private val FADE = 40.dp
