package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes

/** A thin slider with a round white knob, from 0 to 100. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSlider(value: Int, onValueChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Slider(
        value = value.toFloat(),
        onValueChange = { onValueChange(it.toInt()) },
        modifier = modifier.focusRing(Shapes.Pill),
        valueRange = 0f..100f,
        thumb = { Box(Modifier.size(16.dp).background(Color.White, CircleShape)) },
        track = { state ->
            Box(Modifier.fillMaxWidth().height(6.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.22f)), Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth(state.value / 100f).fillMaxHeight().background(Color.White))
            }
        },
    )
}
