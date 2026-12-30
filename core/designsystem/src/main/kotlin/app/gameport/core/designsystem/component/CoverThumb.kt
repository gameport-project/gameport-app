package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.model.Art
import app.gameport.core.designsystem.theme.Shapes

/** The small cover of a line of a list. */
@Composable
fun CoverThumb(art: Art, modifier: Modifier = Modifier, width: Dp = 48.dp) {
    Box(modifier.width(width).aspectRatio(2f / 3f).clip(Shapes.Cover)) {
        GameImage(art = art, contentDescription = null, modifier = Modifier.matchParentSize())
    }
}
