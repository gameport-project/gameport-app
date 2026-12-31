package app.gameport.feature.game

import androidx.compose.material.icons.filled.Delete
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.CompatDetailDialog
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.pick

/** Which window of the page is open. */
internal class GameDialogsState(compatOpen: MutableState<Boolean>) {
    var reinstall by mutableStateOf(false)
    var repair by mutableStateOf(false)
    var compat by compatOpen
    var report by mutableStateOf(false)
    var hide by mutableStateOf(false)
    var uninstall by mutableStateOf(false)
    var play by mutableStateOf(false)
    var dlc by mutableStateOf(false)
    var channel by mutableStateOf(false)
    var failsWarning by mutableStateOf(false)

    /** Play plays. When a new version or a newer patch is waiting, the player is asked first what to do. */
    fun play(flags: GameFlags, actions: GameActions) {
        if (flags.updatePending || flags.patchPending) play = true else actions.onPlay()
    }

    /** A game that most players could not run is installed only after the player has been told. */
    fun install(content: GameUiState.Content, side: GameSide, actions: GameActions) {
        if (content.compat?.level == CompatLevel.FAILS) failsWarning = true else startInstall(content, side, actions)
    }

    /** A game with nothing on the normal channel is installed from another: the player picks one first, unless a channel that exists was already picked for this game. */
    fun startInstall(content: GameUiState.Content, side: GameSide, actions: GameActions) {
        val build = content.game.androidBuild
        if (build?.onlyOnOtherChannels == true && build.channels.none { it.name == side.channelInUse }) channel = true else afterChannel(content, actions)
    }

    /** Owned extra content is offered when installing; what the account lacks cannot be installed. */
    fun afterChannel(content: GameUiState.Content, actions: GameActions) {
        if (content.game.androidBuild?.dlc.orEmpty().none { it.owned }) actions.onInstall(emptySet()) else dlc = true
    }
}

@Composable
internal fun GameDialogs(dialogs: GameDialogsState, content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions) {
    val game = content.game
    if (dialogs.reinstall) {
        ConfirmDialog(
            title = stringResource(R.string.reinstall_title),
            text = stringResource(R.string.reinstall_text),
            confirmLabel = stringResource(R.string.reinstall_confirm),
            confirmIcon = Icons.Filled.Refresh,
            dismissLabel = stringResource(R.string.repair_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { dialogs.reinstall = false; actions.onReinstallFromScratch() },
            onDismiss = { dialogs.reinstall = false },
        )
    }
    if (dialogs.repair) {
        ConfirmDialog(
            title = stringResource(R.string.repair_title),
            text = stringResource(R.string.repair_text),
            confirmLabel = stringResource(R.string.repair_confirm),
            confirmIcon = Icons.Filled.Download,
            dismissLabel = stringResource(R.string.repair_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { dialogs.repair = false; actions.onRepair() },
            onDismiss = { dialogs.repair = false },
        )
    }
    // The troubleshooting the player asks for: its window, and the two questions it can lead to (the same as the notifications lead to).
    TroubleshootDialog(side.troubleshoot, onPlay = actions.onPlay, onAskRepair = { dialogs.repair = true }, onAskReinstall = { dialogs.reinstall = true })
    if (dialogs.uninstall) {
        ConfirmDialog(
            title = stringResource(R.string.game_settings_uninstall_title, game.name),
            text = stringResource(R.string.game_settings_uninstall_confirm),
            confirmLabel = stringResource(R.string.game_settings_uninstall),
            confirmIcon = Icons.Filled.Delete,
            dismissLabel = stringResource(R.string.game_settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { dialogs.uninstall = false; actions.onUninstall() },
            onDismiss = { dialogs.uninstall = false },
            danger = true,
        )
    }
    if (dialogs.compat) CompatDetails(content, side, actions.onCompatDetailsOpened) { dialogs.compat = false }
    if (dialogs.hide) HideDialog(onHide = { dialogs.hide = false; actions.onSetHidden(true) }, onDismiss = { dialogs.hide = false })
    if (dialogs.report) ReportDialog(game.name, side.report) { dialogs.report = false; side.report.onResetProgress(); side.report.onFilesSeen() }
    if (dialogs.play) PlayPendingDialog(flags, actions) { dialogs.play = false }
    if (dialogs.channel) {
        ChannelChoiceDialog(
            channels = game.androidBuild?.channels.orEmpty().filter { !it.passwordRequired },
            onDismiss = { dialogs.channel = false },
            onConfirm = { name ->
                dialogs.channel = false
                actions.onChannelChosen(name)
                dialogs.afterChannel(content, actions)
            },
        )
    }
    val compat = content.compat
    if (dialogs.failsWarning && compat != null) {
        ConfirmDialog(
            title = stringResource(R.string.game_compat_warning_title),
            text = stringResource(R.string.game_compat_warning_text, compatSubject(compat)),
            confirmLabel = stringResource(R.string.game_compat_warning_install),
            confirmIcon = Icons.Filled.Download,
            dismissLabel = stringResource(R.string.game_compat_warning_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { dialogs.failsWarning = false; dialogs.startInstall(content, side, actions) },
            onDismiss = { dialogs.failsWarning = false },
        )
    }
    if (dialogs.dlc) {
        DlcDialog(
            game = game,
            dlc = game.androidBuild?.dlc.orEmpty().filter { it.owned },
            onDismiss = { dialogs.dlc = false },
            onConfirm = { chosen -> dialogs.dlc = false; actions.onInstall(chosen) },
        )
    }
}

/** The details behind the compatibility label. */
@Composable
private fun CompatDetails(content: GameUiState.Content, side: GameSide, onOpened: () -> Unit, onDismiss: () -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    val compat = content.compat
    // The lines of the relay are asked for when the details open (the totals of the models show meanwhile).
    LaunchedEffect(Unit) { onOpened() }
    CompatDetailDialog(
        gameName = content.game.name,
        level = compat?.level,
        verdictLabel = compat?.let { compatChipLabel(it) },
        scope = compat?.scope,
        counts = content.compatCounts,
        reports = side.compatReports?.reports,
        turn = side.compatReports?.turns?.get(content.deviceKind),
        deviceKind = content.deviceKind,
        deviceModel = content.deviceModel,
        appVersion = content.appVersion,
        incompatibleTitle = content.incompatible?.title?.pick(language),
        incompatibleText = content.incompatible?.text?.pick(language),
        onDismiss = onDismiss,
    )
}

@Composable
private fun HideDialog(onHide: () -> Unit, onDismiss: () -> Unit) {
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_hide_title)) },
        text = { Text(stringResource(R.string.game_hide_text)) },
        // Hiding only takes the game out of view: red, but softer than what removes something.
        confirmButton = {
            OutlinedButton(
                onClick = onHide,
                modifier = Modifier.focusRing(Shapes.Pill),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = HideRed.copy(alpha = 0.14f), contentColor = HideRed),
                border = BorderStroke(1.dp, HideRed.copy(alpha = 0.7f)),
            ) {
                Icon(Icons.Filled.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.game_hide))
            }
        },
        dismissButton = { PillButton(stringResource(R.string.game_hide_cancel), Icons.Filled.Close, onDismiss) },
    )
}

/** Play was pressed while a new version or a newer patch waits: a few words and the buttons one under the other. */
@Composable
private fun PlayPendingDialog(flags: GameFlags, actions: GameActions, onDismiss: () -> Unit) {
    BackdropDialog(
        onDismissRequest = onDismiss,
        minWidth = 260.dp,
        maxWidth = 280.dp,
        title = { Text(stringResource(R.string.game_play_pending_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // A small orange wrench, the one of the patch button, when the sentence is about the patch.
                    if (flags.patchPending) Icon(Icons.Filled.Build, contentDescription = null, tint = NoteColors.Orange, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                    Text(stringResource(when {
                        flags.updatePending && flags.patchPending -> R.string.game_play_pending_both
                        flags.updatePending -> R.string.issue_update_available
                        else -> R.string.issue_patch_outdated
                    }))
                }
                val wide = Modifier.fillMaxWidth()
                PillButton(stringResource(R.string.game_play), Icons.Filled.PlayArrow, { onDismiss(); actions.onPlay() }, wide, app.gameport.core.designsystem.component.ButtonKind.PRIMARY)
                if (flags.updatePending) PillButton(stringResource(R.string.issue_update_action), Icons.Filled.Download, { onDismiss(); actions.onUpdate() }, wide)
                if (flags.patchPending) PillButton(stringResource(R.string.issue_patch_outdated_action), Icons.Filled.Build, { onDismiss(); actions.onRepatch() }, wide)
                PillButton(stringResource(R.string.repair_cancel), Icons.Filled.Close, onDismiss, wide)
            }
        },
    )
}
