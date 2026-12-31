package app.gameport.feature.game

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.DangerTextButton
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.model.DlcContent
import app.gameport.core.model.Game
import app.gameport.core.model.VersionOption

/** Asked when a download holds several builds and none clearly fits this device. */
@Composable
internal fun VersionDialog(options: List<VersionOption>, onChosen: (String?) -> Unit) {
    BackdropDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.game_choose_version_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.game_choose_version_message))
                options.forEach { option ->
                    val kind = stringResource(if (option.forHeadset) R.string.game_version_headset else R.string.game_version_flat)
                    PillButton("$kind · ${option.versionName ?: option.versionCode}", Icons.Filled.Download, { onChosen(option.id) }, Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {},
        dismissButton = { CancelInstallButton { onChosen(null) } },
    )
}

/** A copy of the game that GamePort did not install is on the device: keep it, or uninstall it so this version can be installed. */
@Composable
internal fun DuplicateDialog(otherGamePort: String?, onChosen: (Boolean) -> Unit) {
    BackdropDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.game_duplicate_title)) },
        text = { Text(if (otherGamePort != null) stringResource(R.string.game_duplicate_other_gameport, otherGamePort) else stringResource(R.string.game_duplicate_message)) },
        confirmButton = { PillButton(stringResource(R.string.game_duplicate_replace), Icons.Filled.Delete, { onChosen(true) }, kind = ButtonKind.DESTRUCTIVE) },
        dismissButton = { PillButton(stringResource(R.string.game_duplicate_keep), Icons.Filled.Check, { onChosen(false) }) },
    )
}

/** Asked when Install is pressed: which owned extras to add. Nothing is ticked by default. */
@Composable
internal fun DlcDialog(game: Game, dlc: List<DlcContent>, onDismiss: () -> Unit, onConfirm: (Set<Int>) -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(emptySet<Int>()) }
    val build = game.androidBuild
    val download = (build?.downloadBytes ?: 0L) + dlc.filter { it.appId in selected }.sumOf { it.downloadBytes }
    val installed = (build?.installBytes ?: 0L) + dlc.filter { it.appId in selected }.sumOf { it.installBytes }
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_dlc_title)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                dlc.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selected = if (item.appId in selected) selected - item.appId else selected + item.appId
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = item.appId in selected, onCheckedChange = null)
                        Column(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
                            Text(item.name, style = MaterialTheme.typography.bodyLarge)
                            Text(Formatter.formatFileSize(context, item.downloadBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val label = stringResource(R.string.game_dlc_install, Formatter.formatFileSize(context, download), Formatter.formatFileSize(context, installed))
            // Both sizes are said: the words wrap rather than being cut.
            Button(onClick = { onConfirm(selected) }) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(label)
            }
        },
        dismissButton = { CancelInstallButton(onDismiss) },
    )
}

/** Giving up what was about to be installed. */
@Composable
private fun CancelInstallButton(onClick: () -> Unit) {
    DangerTextButton(onClick = onClick) {
        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.game_cancel))
    }
}
