package app.gameport.feature.ports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortEntry
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.MainActionButton
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.MessageInfo
import app.gameport.core.install.SharedStorageAccess
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState

private val BESIDE_WIDTH = 150.dp

/** The one thing to do, under the cover. A failure before the install offers what is missing. */
@Composable
internal fun PortMainAction(ui: PortUi, entry: PortEntry, actions: PortPageActions) {
    val state = ui.install
    when {
        state is PortInstallState.Failed -> when (state.error) {
            // What is missing is one tap away: the account, or the permission.
            PortError.NOT_SIGNED_IN -> MainActionButton(stringResource(R.string.port_sign_in), Icons.Outlined.Person, actions.onSignIn)
            PortError.NEEDS_STORAGE_ACCESS -> MainActionButton(
                stringResource(if (SharedStorageAccess.usesPermission()) R.string.port_allow_storage else R.string.port_allow_files),
                Icons.Filled.FolderOpen,
                actions.onAllowFiles,
            )
            // Another folder has to be chosen, or nothing can be done from here: only to give up.
            PortError.NOT_INSTALLABLE, PortError.MANUAL_NOT_FOUND, PortError.MANUAL_OVERLAP -> MainActionButton(stringResource(R.string.port_cancel), Icons.Filled.Close, actions.onDismissError, secondary = true)
            else -> MainActionButton(stringResource(R.string.port_retry), Icons.Filled.Refresh, actions.onRetry)
        }
        // Playable: the port is there and so are the games it needs. Otherwise the same button does what is missing, in the order it must be done.
        // Without the files only the player can bring it is not said to be playable, and can still be opened: several choose them inside.
        ui.canOpen -> if (ui.ready) {
            MainActionButton(stringResource(R.string.port_play), Icons.Filled.PlayArrow, actions.onPlay)
        } else {
            MainActionButton(stringResource(R.string.port_open), Icons.AutoMirrored.Filled.OpenInNew, actions.onPlay)
        }
        else -> MainActionButton(
            stringResource(if (ui.installed) R.string.port_data_get else R.string.port_install),
            Icons.Filled.Download, actions.onInstall, enabled = entry.installable,
        )
    }
}

/** The commands beside the main action, or null when there is none: give up after a failure, bring what is newer, and for a guest (no header menu) the uninstall. */
internal fun portBeside(ui: PortUi, actions: PortPageActions, signedIn: Boolean): (@Composable () -> Unit)? {
    val state = ui.install
    val gaveUp = state is PortInstallState.Failed && state.error !in listOf(PortError.NOT_INSTALLABLE, PortError.MANUAL_NOT_FOUND, PortError.MANUAL_OVERLAP)
    val update = state == null && ui.canOpen && ui.update.any
    val uninstall = state == null && ui.canOpen && !signedIn
    if (!gaveUp && !update && !uninstall) return null
    return {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap), verticalAlignment = Alignment.CenterVertically) {
            if (gaveUp) PillButton(stringResource(R.string.port_cancel), Icons.Filled.Close, actions.onDismissError, Modifier.width(BESIDE_WIDTH), height = Dimens.MainActionHeight)
            if (update) UpdateButton(ui, actions.onUpdate)
            if (uninstall) UninstallButton(ui, actions.onUninstall)
        }
    }
}

/** Says what it brings: the voices only, or a newer version. The blue dot says there is something new. */
@Composable
private fun UpdateButton(ui: PortUi, onUpdate: () -> Unit) {
    val voices = !ui.update.app && ui.update.voices.containsAll(ui.update.games)
    Box {
        PillButton(stringResource(if (voices) R.string.port_update_voices else R.string.port_update), Icons.Filled.Sync, onUpdate, Modifier.width(BESIDE_WIDTH), height = Dimens.MainActionHeight)
        Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 14.dp).size(9.dp).background(MessageInfo, CircleShape))
    }
}

@Composable
private fun UninstallButton(ui: PortUi, onUninstall: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    CircleButton(Icons.Filled.Delete, stringResource(R.string.port_uninstall), { asking = true }, kind = ButtonKind.DESTRUCTIVE, size = Dimens.MainActionHeight)
    if (asking) UninstallDialog(ui, onDismiss = { asking = false }) { asking = false; onUninstall() }
}

/** Asked before the port is removed. */
@Composable
internal fun UninstallDialog(ui: PortUi, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.port_uninstall_title, ui.entry?.manifest?.name.orEmpty()),
        text = stringResource(R.string.port_uninstall_text),
        confirmLabel = stringResource(R.string.port_uninstall),
        confirmIcon = Icons.Filled.Delete,
        dismissLabel = stringResource(R.string.port_cancel),
        dismissIcon = Icons.Filled.Close,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        danger = true,
        icon = Icons.Filled.Delete,
    )
}
