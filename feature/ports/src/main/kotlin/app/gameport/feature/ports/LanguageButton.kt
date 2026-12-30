package app.gameport.feature.ports

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.GlassIconButton
import app.gameport.core.ports.SteamLanguage

/**
 * The cog that opens the choice of the language of the games downloaded from Steam: their voices and texts. Automatic follows the language of the
 * device; English is the base files, any other language is a download of its own that comes with the game.
 */
@Composable
internal fun LanguageButton(selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    GlassIconButton(onClick = { open = true }) {
        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.port_language_title))
    }
    if (open) {
        BackdropDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.port_language_title)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.port_language_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LanguageRow(stringResource(R.string.port_language_auto), selected == "auto" || selected.isEmpty()) { onSelect("auto"); open = false }
                    SteamLanguage.offered.forEach { (name, label) ->
                        LanguageRow(label, selected == name) { onSelect(name); open = false }
                    }
                }
            },
            confirmButton = { Button(onClick = { open = false }) { Text(stringResource(R.string.ports_filters_done)) } },
        )
    }
}

@Composable
private fun LanguageRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
