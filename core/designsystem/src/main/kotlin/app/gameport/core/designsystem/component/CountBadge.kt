package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.InkOnLight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** The number on the corner of a button. Nothing at 0. Place it with [modifier], usually `Modifier.align(Alignment.TopEnd)`. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    if (count <= 0) return
    Text(
        count.toString(),
        style = MaterialTheme.typography.labelSmall,
        color = if (color.luminance() > 0.3f) InkOnLight else Color.White,
        maxLines = 1,
        modifier = modifier.defaultMinSize(17.dp, 17.dp).background(color, CircleShape).padding(horizontal = 3.dp).wrapContentSize(),
    )
}
