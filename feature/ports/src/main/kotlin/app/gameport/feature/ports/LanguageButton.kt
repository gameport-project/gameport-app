package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.ui.unit.Dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.ChoiceRow
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.ports.SteamLanguage

/**
 * The button that opens the choice of the language of the games downloaded from Steam: their voices and texts. Automatic follows the language of the
 * device; English is the base files, any other language is a download of its own that comes with the game.
 */
@Composable
internal fun LanguageButton(selected: String, onSelect: (String) -> Unit, height: Dp) {
    var open by remember { mutableStateOf(false) }
    PillButton(stringResource(R.string.port_language_title), Icons.Filled.Language, { open = true }, Modifier.focusRing(Shapes.Pill), height = height)
    if (open) {
        BackdropDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.port_language_title)) },
            // The window scrolls its text itself.
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.port_language_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LanguageRow(stringResource(R.string.port_language_auto), selected == "auto" || selected.isEmpty()) { onSelect("auto"); open = false }
                    SteamLanguage.offered.forEach { (name, label) ->
                        LanguageRow(label, selected == name) { onSelect(name); open = false }
                    }
                }
            },
            confirmButton = { PillButton(stringResource(R.string.ports_filters_done), Icons.Filled.Check, { open = false }, Modifier.focusRing(Shapes.Pill), kind = ButtonKind.PRIMARY, height = TOUCH) },
        )
    }
}

@Composable
private fun LanguageRow(label: String, selected: Boolean, onClick: () -> Unit) {
    ChoiceRow(label, selected, onClick, Modifier.focusRing(Shapes.Pill).heightIn(min = TOUCH))
}
