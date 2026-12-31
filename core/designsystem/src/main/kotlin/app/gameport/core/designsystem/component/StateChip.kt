package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes

/** A small label that says a state, in its [color]: faintly filled with it, or only edged with it when [outlined]. */
@Composable
fun StateChip(label: String, color: Color, modifier: Modifier = Modifier, icon: ImageVector? = null, outlined: Boolean = false) {
    val surface = if (outlined) Modifier.border(1.dp, color.copy(alpha = 0.75f), Shapes.Pill) else Modifier.background(color.copy(alpha = 0.14f))
    Row(
        modifier.heightIn(min = 26.dp).clip(Shapes.Pill).then(surface).padding(horizontal = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1)
    }
}
