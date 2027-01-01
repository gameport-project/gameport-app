package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.InkOnLight
import app.gameport.core.designsystem.theme.LocalGlassTransparency
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.ui.draw.clip
import app.gameport.core.designsystem.theme.glassControlFill

/** The way from a section to all of it, at the end of its title: a small pill edged in the section's [color], with its chevron on a disc of that colour. */
@Composable
fun SectionLink(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Color.White, iconOnly: Boolean = false) {
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .focusRing(Shapes.Pill)
            .clip(Shapes.Pill)
            .background(glassControlFill(LocalGlassTransparency.current))
            .border(1.dp, color.copy(alpha = 0.55f), Shapes.Pill)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 34.dp)
            .padding(start = if (iconOnly) 5.dp else 16.dp, top = 4.dp, end = 5.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!iconOnly) Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
        Box(Modifier.size(24.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = label.takeIf { iconOnly }, tint = InkOnLight, modifier = Modifier.size(18.dp))
        }
    }
}
