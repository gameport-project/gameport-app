package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.GlassBorderStrong
import app.gameport.core.designsystem.theme.LocalGlassTransparency
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glassControlFill

/** A choice of a filter or of a sort, as a pill: tinted with [accent] while it is on. */
@Composable
fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Color = Color.Unspecified, leading: (@Composable () -> Unit)? = null, textColor: Color = Color.White) {
    val colour = if (accent == Color.Unspecified) MaterialTheme.colorScheme.primary else accent
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .focusRing(Shapes.Pill)
            .heightIn(min = Dimens.Control)
            .clip(Shapes.Pill)
            .background(if (selected) colour.copy(alpha = 0.22f) else glassControlFill(LocalGlassTransparency.current))
            .border(1.dp, if (selected) colour.copy(alpha = 0.75f) else GlassBorderStrong, Shapes.Pill)
            .selectable(selected, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Text(label, style = MaterialTheme.typography.labelLarge, color = textColor)
    }
}
