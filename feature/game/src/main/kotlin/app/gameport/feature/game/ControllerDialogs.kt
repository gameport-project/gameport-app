package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.ChoiceRow
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.glassTextFieldColors
import app.gameport.core.model.ControlRef
import app.gameport.core.model.ControllerLayout

/** The window that asks for the name of a profile, while a mapping is being saved. */
@Composable
internal fun ProfileNameDialog(count: Int, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val suggestion = stringResource(R.string.controllers_profiles_default_name, count + 1)
    var name by remember { mutableStateOf(suggestion) }
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.controllers_profiles_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(app.gameport.core.model.SavedControllerProfiles.MAX_NAME) },
                    label = { Text(stringResource(R.string.controllers_profiles_name)) },
                    singleLine = true,
                    colors = glassTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.controllers_profiles_save_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            PillButton(
                stringResource(R.string.controllers_profiles_save_confirm),
                Icons.Filled.Save,
                { onSave(name) },
                kind = ButtonKind.PRIMARY,
                enabled = app.gameport.core.model.SavedControllerProfiles.cleanName(name).isNotEmpty(),
            )
        },
        dismissButton = { PillButton(stringResource(R.string.game_settings_cancel), Icons.Filled.Close, onDismiss) },
    )
}

/** Where one control of the Steam Frame goes: it may be several of this device, the ones ticked here. None ticked: nowhere. */
@Composable
internal fun CaptureDialog(source: ControlRef, initial: List<ControlRef>, onApply: (List<ControlRef>) -> Unit, onDismiss: () -> Unit) {
    var picked by remember(source) { mutableStateOf(initial) }
    BackdropDialog(
        onDismissRequest = onDismiss,
        maxHeight = dialogMaxHeight(),
        title = { Text(stringResource(R.string.controllers_choose_title, controlLabel(source.group))) },
        text = {
            // No scrolling of its own: the dialog already scrolls its text, and a scrolling column inside it is measured without a limit, which crashes.
            Column {
                Text(stringResource(R.string.controllers_choose_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                ControllerLayout.targets.forEach { target ->
                    ChoiceRow(targetLabel(target), target in picked, { picked = if (target in picked) picked - target else picked + target }, role = Role.Checkbox)
                }
            }
        },
        confirmButton = { PillButton(stringResource(R.string.controllers_apply), Icons.Filled.Check, { onApply(picked) }, kind = ButtonKind.PRIMARY) },
        dismissButton = { PillButton(stringResource(R.string.game_settings_cancel), Icons.Filled.Close, onDismiss) },
    )
}
