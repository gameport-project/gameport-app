package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes

private val SliderMark = Color(0xFFFFC107)

/** A thin slider with a round knob, over [range] (a percentage by default). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    range: IntRange = 0..100,
    color: Color = Color.White,
    /** A value marked in amber on the track. */
    mark: Int? = null,
    enabled: Boolean = true,
) {
    Slider(
        value = value.toFloat(),
        onValueChange = { onValueChange(it.toInt()) },
        modifier = modifier.focusRing(Shapes.Pill).alpha(if (enabled) 1f else 0.4f),
        enabled = enabled,
        valueRange = range.first.toFloat()..range.last.toFloat(),
        thumb = { Box(Modifier.size(16.dp).background(color, CircleShape)) },
        track = { state ->
            Box(Modifier.fillMaxWidth().height(32.dp), Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.22f)), Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth(((state.value - range.first) / (range.last - range.first)).coerceIn(0f, 1f)).fillMaxHeight().background(color))
                }
                if (mark != null && mark in range) {
                    Box(Modifier.fillMaxWidth((mark - range.first).toFloat() / (range.last - range.first)).height(32.dp), Alignment.CenterEnd) {
                        Box(Modifier.width(3.dp).height(32.dp).background(SliderMark))
                    }
                }
            }
        },
    )
}
