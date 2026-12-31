package app.gameport.feature.ports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.ports.SteamLanguage

/**
 * The button that opens the choice of the language of the games downloaded from Steam: their voices and texts. Automatic follows the language of the
 * device; English is the base files, any other language is a download of its own that comes with the game.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LanguageButton(selected: String, onSelect: (String) -> Unit, height: Dp, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    PillButton(stringResource(R.string.port_language_title), Icons.Filled.Language, { open = true }, modifier, enabled = enabled, height = height)
    if (open) {
        BackdropDialog(
            onDismissRequest = { open = false },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(44.dp).clip(Shapes.Cover).background(Color.White.copy(alpha = 0.10f)), Alignment.Center) {
                        Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                    Text(stringResource(R.string.port_language_title))
                }
            },
            // The window scrolls its text itself.
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.port_language_hint))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        FilterPill(stringResource(R.string.port_language_auto), selected == "auto" || selected.isEmpty(), { onSelect("auto"); open = false })
                        SteamLanguage.offered.forEach { (name, label) -> FilterPill(label, selected == name, { onSelect(name); open = false }) }
                    }
                }
            },
            confirmButton = { PillButton(stringResource(R.string.ports_filters_done), Icons.Filled.Check, { open = false }, Modifier.fillMaxWidth(), kind = ButtonKind.PRIMARY, height = TOUCH) },
        )
    }
}
