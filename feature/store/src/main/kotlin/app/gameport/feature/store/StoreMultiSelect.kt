package app.gameport.feature.store

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropMenu
import app.gameport.core.designsystem.component.ChoiceRow
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.Dimens

/** A choice of a dropdown: the key it stands for, the line it has in the list, and the short name it has in the summary. */
internal data class Option(val key: String, val line: String, val short: String)

/**
 * A dropdown where several things can be ticked, in one button instead of a long list of chips. The list opens against the button and stays open while
 * choosing; the button says what is ticked.
 */
@Composable
internal fun MultiSelect(placeholder: String, options: List<Option>, selected: Set<String>, onToggle: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val chosen = options.filter { it.key in selected }
    val summary = when {
        chosen.isEmpty() -> placeholder
        chosen.size <= 2 -> chosen.joinToString(", ") { it.short }
        else -> chosen.take(2).joinToString(", ") { it.short } + " +" + (chosen.size - 2)
    }
    Box(Modifier.fillMaxWidth()) {
        GlassButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().height(Dimens.Control)) {
            Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ExpandMore, contentDescription = null)
        }
        BackdropMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.heightIn(max = minOf(320.dp, dialogMaxHeight())).verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    ChoiceRow(option.line, option.key in selected, onClick = { onToggle(option.key) }, role = Role.Checkbox)
                }
            }
        }
    }
}
