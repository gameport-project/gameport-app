package app.gameport.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.GlassSwitch
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingRow

/** A switch with, while it is not at its default, a button that puts it back. */
@Composable
internal fun ResettableSwitch(title: Int, description: Int, checked: Boolean, default: Boolean, icon: ImageVector, onChanged: (Boolean) -> Unit) {
    SettingRow(stringResource(title), Modifier, text = stringResource(description), icon = icon, onClick = { onChanged(!checked) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (checked != default) ResetDot { onChanged(default) }
            GlassSwitch(checked = checked, onCheckedChange = null)
        }
    }
}

/** A choice among a few values given by their index, as [SegmentedSetting]. */
@Composable
internal fun SizeSetting(title: Int, icon: ImageVector, options: List<Int>, selected: Int, default: Int, description: Int? = null, onSelect: (Int) -> Unit) {
    SegmentedSetting(
        title, icon, options.indices.toList(), selected, { stringResource(options[it]) }, onSelect,
        text = description?.let { stringResource(it) }, onReset = if (selected == default) null else ({ onSelect(default) }),
    )
}

/** Puts a whole section back to the creator's defaults, after a confirmation. */
@Composable
internal fun ResetSection(label: Int, message: Int, onConfirm: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(label),
            text = stringResource(message),
            confirmLabel = stringResource(R.string.settings_reset_confirm),
            confirmIcon = Icons.Filled.RestartAlt,
            dismissLabel = stringResource(R.string.settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { confirming = false; onConfirm() },
            onDismiss = { confirming = false },
            danger = true,
        )
    }
    SettingRow(stringResource(label), icon = Icons.Outlined.RestartAlt) {
        PillButton(stringResource(R.string.settings_reset_confirm), Icons.Filled.RestartAlt, { confirming = true }, Modifier, ButtonKind.DESTRUCTIVE)
    }
}
