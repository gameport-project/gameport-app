package app.gameport.feature.settings

import app.gameport.core.designsystem.component.TiledDialogTitle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AdaptiveSettingRow
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.PatchAllInfo

/**
 * The general setting that gives the disguise for the store of the device to every game installed from now on, and the button that gives it to the games already installed: those never
 * move by themselves. The button is there only while the setting is on and some game can be moved, or while a run goes on.
 */
@Composable
internal fun DisguiseSection(always: Boolean, onAlwaysChanged: (Boolean) -> Unit, games: List<Pair<Int, String>>, run: PatchAllInfo, onMove: (List<Int>) -> Unit, onShowRun: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    PlainSwitch(R.string.settings_disguise, R.string.settings_disguise_description, always, Icons.Outlined.Shield, onAlwaysChanged)
    val moving = run.running && run.progress?.disguise == true
    if (!moving && (!always || games.isEmpty())) return
    AdaptiveSettingRow(
        stringResource(R.string.settings_disguise_installed),
        text = if (games.isEmpty()) stringResource(R.string.settings_disguise_installed_running)
        else pluralStringResource(R.plurals.settings_disguise_installed_description, games.size, games.size),
        icon = Icons.Outlined.Refresh,
    ) {
        // One run at a time: while the games are being patched for another reason, the button waits.
        PillButton(
            stringResource(if (moving) R.string.settings_patch_all_show else R.string.settings_disguise_installed_button), Icons.Filled.Build,
            { if (moving) onShowRun() else confirming = true }, Modifier, enabled = moving || !run.running,
        )
    }
    if (confirming && games.isNotEmpty() && !run.running) {
        BackdropDialog(
            onDismissRequest = { confirming = false },
            maxHeight = dialogMaxHeight(),
            title = { TiledDialogTitle(Icons.Filled.Build, pluralStringResource(R.plurals.settings_disguise_confirm_title, games.size, games.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_disguise_confirm_text))
                    Text(stringResource(R.string.settings_disguise_confirm_kept), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(games.joinToString("\n") { it.second }, style = MaterialTheme.typography.titleSmall)
                }
            },
            confirmButton = {
                PillButton(
                    stringResource(R.string.settings_disguise_confirm_button), Icons.Filled.Build,
                    { confirming = false; onMove(games.map { it.first }) }, Modifier, ButtonKind.PRIMARY,
                )
            },
            dismissButton = { PillButton(stringResource(R.string.settings_cancel), Icons.Filled.Close, { confirming = false }, Modifier) },
        )
    }
}
