package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.GlassFill
import app.gameport.core.designsystem.theme.Shapes

/** The icon at the start of a card: on a small square, faintly lit. */
@Composable
fun IconTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Color.Unspecified, size: Dp = 36.dp) {
    Box(modifier.size(size).clip(Shapes.Cover).background(GlassFill), Alignment.Center) {
        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint, modifier = Modifier.size(20.dp))
    }
}
