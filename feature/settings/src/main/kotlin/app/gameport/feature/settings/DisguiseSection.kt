package app.gameport.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.model.PatchAllInfo

/**
 * The general setting that gives the disguise for the store of the device to every game installed from now on, and the button that gives it to the games already installed: those never
 * move by themselves. The button is there only while the setting is on and some game can be moved, or while a run goes on.
 */
@Composable
internal fun DisguiseSection(always: Boolean, onAlwaysChanged: (Boolean) -> Unit, games: List<Pair<Int, String>>, run: PatchAllInfo, onMove: (List<Int>) -> Unit, onShowRun: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_disguise), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.settings_disguise_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = always, onCheckedChange = onAlwaysChanged)
    }
    val moving = run.running && run.progress?.disguise == true
    if (!moving && (!always || games.isEmpty())) return
    Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_disguise_installed), style = MaterialTheme.typography.titleMedium)
            Text(
                if (games.isEmpty()) stringResource(R.string.settings_disguise_installed_running)
                else pluralStringResource(R.plurals.settings_disguise_installed_description, games.size, games.size),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // One run at a time: while the games are being patched for another reason, the button waits.
        GlassButton(onClick = { if (moving) onShowRun() else confirming = true }, enabled = moving || !run.running) {
            Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (moving) R.string.settings_patch_all_show else R.string.settings_disguise_installed_button))
        }
    }
    if (confirming && games.isNotEmpty() && !run.running) {
        BackdropDialog(
            onDismissRequest = { confirming = false },
            maxHeight = dialogMaxHeight(),
            title = { Text(pluralStringResource(R.plurals.settings_disguise_confirm_title, games.size, games.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_disguise_confirm_text))
                    Text(stringResource(R.string.settings_disguise_confirm_kept), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(games.joinToString("\n") { it.second }, style = MaterialTheme.typography.titleSmall)
                }
            },
            confirmButton = {
                GlassButton(onClick = { confirming = false; onMove(games.map { it.first }) }) {
                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_disguise_confirm_button))
                }
            },
            dismissButton = { GlassButton(onClick = { confirming = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
}
