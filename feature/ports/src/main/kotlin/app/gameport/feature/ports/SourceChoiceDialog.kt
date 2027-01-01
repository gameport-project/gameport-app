package app.gameport.feature.ports

import app.gameport.core.designsystem.component.TiledDialogTitle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import app.gameport.core.catalog.DataSpec
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.SourceSelections
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.DangerTextButton
import java.util.Locale

/**
 * Asked when a port reads the files of several games from Steam (SourceVR reads Half-Life 2, Portal, the Episodes…): which of them to
 * download. What a game needs is taken with it, and what the port cannot do without cannot be unticked.
 */
@Composable
internal fun SourceChoiceDialog(manifest: PortManifest, data: DataSpec, onDismiss: () -> Unit, onConfirm: (Set<String>) -> Unit) {
    val language = Locale.getDefault().language
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val selection = SourceSelections.resolve(data, chosen)
    val rows = data.sources.filter { it.type != "user-file" || it.id in data.anyOf }
    val others = data.sources.filter { it.type == "user-file" && it.required && it.id !in data.anyOf }
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { TiledDialogTitle(Icons.Filled.SportsEsports, stringResource(R.string.choose_games_title)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.choose_games_text, manifest.name), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                rows.forEach { source ->
                    val forced = source.id in selection.forced
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !forced) { chosen = if (source.id in chosen) chosen - source.id else chosen + source.id },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = source.id in selection.taken, onCheckedChange = null, enabled = !forced)
                        Column(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
                            Text(source.label.inLanguage(language).ifEmpty { source.id }, style = MaterialTheme.typography.bodyLarge)
                            if (forced) Text(stringResource(R.string.choose_games_required), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else if (source.type != "steam") Text(stringResource(R.string.choose_games_yours), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (others.isNotEmpty()) {
                    Text(
                        stringResource(R.string.choose_games_others, others.joinToString { it.label.inLanguage(language).ifEmpty { it.id } }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(selection.taken) }, enabled = selection.complete) { Text(stringResource(R.string.choose_games_install)) } },
        dismissButton = { DangerTextButton(onClick = onDismiss) { Text(stringResource(R.string.port_cancel)) } },
    )
}
