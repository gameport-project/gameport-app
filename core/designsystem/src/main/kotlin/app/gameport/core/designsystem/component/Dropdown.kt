package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.Dimens
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Pick one from a list: a pill showing the choice, the list on the same glass as the notifications. */
@Composable
fun <T> GlassDropdown(
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    /** As wide as it is given: the choice at the left, the chevron at the right. */
    fill: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlassButton(onClick = { open = true }, enabled = enabled, modifier = modifier.height(Dimens.Control), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(optionLabel(selected), maxLines = 1, modifier = (if (fill) Modifier.weight(1f) else Modifier).padding(start = if (icon != null) 8.dp else 0.dp, end = 8.dp))
            DropdownChevron()
        }
        BackdropMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                BackdropMenuItem(
                    label = optionLabel(option),
                    selected = option == selected,
                    onClick = { open = false; onSelect(option) },
                )
            }
        }
    }
}

/** The mark of whatever opens a list: without it, a pill that sorts looks like a button that does something at once. */
@Composable
fun DropdownChevron(modifier: Modifier = Modifier) {
    Icon(Icons.Filled.ExpandMore, contentDescription = null, modifier = modifier.size(18.dp))
}
