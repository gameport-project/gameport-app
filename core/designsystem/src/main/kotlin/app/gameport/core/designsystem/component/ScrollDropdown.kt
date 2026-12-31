package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes

/** A [GlassDropdown] whose list scrolls, for one that can be taller than the window: every entry stays reachable. */
@Composable
fun <T> ScrollDropdown(options: List<T>, selected: T, optionLabel: @Composable (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlassButton(onClick = { open = true }, modifier = modifier.focusRing(Shapes.Pill).height(Dimens.Control)) {
            Text(optionLabel(selected), maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp))
            Icon(Icons.Filled.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        BackdropMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.heightIn(max = dialogMaxHeight(0.6f)).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                options.forEach { option ->
                    BackdropMenuItem(label = optionLabel(option), selected = option == selected, onClick = { open = false; onSelect(option) })
                }
            }
        }
    }
}
