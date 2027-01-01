package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GameInstallCard
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GameFailedCard
import app.gameport.core.designsystem.component.PanelButtonHeight
import app.gameport.core.designsystem.component.MainActionButton
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.installErrorText
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.install.ExpansionStorageAccess
import app.gameport.core.model.ExtraPlanItem
import app.gameport.core.model.InstallError
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep
import app.gameport.core.model.reportable

/**
 * The main action, under the cover: install, resume, or play. Null when the state has none there: an install going on or failed has its own card ([gameBanner]), a game whose files
 * are missing or that the device refused has its way out in the messages, and a game with no licence has none.
 */
@Composable
internal fun actionColumn(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, dialogs: GameDialogsState): (@Composable () -> Unit)? {
    if (flags.gone) return null
    return when (val install = content.install) {
        InstallState.NotInstalled -> {
            {
                val against = content.incompatible?.warns == false
                MainActionButton(stringResource(if (against) R.string.game_install_anyway else R.string.game_install), Icons.Filled.Download, { dialogs.install(content, side, actions) }, secondary = against)
            }
        }
        InstallState.Interrupted -> {
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MainActionButton(stringResource(R.string.game_resume), Icons.Filled.PlayArrow, { actions.onInstall(null) })
                    PillButton(stringResource(R.string.game_discard), Icons.Filled.Delete, actions.onDiscard, Modifier.fillMaxWidth(), ButtonKind.DESTRUCTIVE)
                }
            }
        }
        is InstallState.ChoosingVersion -> {
            {
                VersionDialog(install.options, onChosen = actions.onVersionChosen)
                Text(stringResource(R.string.game_choose_version_waiting), style = MaterialTheme.typography.bodyMedium)
            }
        }
        is InstallState.ChoosingDuplicate -> {
            {
                DuplicateDialog(otherGamePort = install.otherGamePort, onChosen = actions.onDuplicateChosen)
                Text(stringResource(R.string.game_choose_version_waiting), style = MaterialTheme.typography.bodyMedium)
            }
        }
        is InstallState.Installed -> if (!flags.canPlayHere) null else {
            {
                // On a channel other than the normal one, the button says which.
                val label = when {
                    flags.playAnyway -> stringResource(R.string.game_play_anyway)
                    flags.playChannel != null -> stringResource(R.string.game_play_channel, flags.playChannel)
                    else -> stringResource(R.string.game_play)
                }
                MainActionButton(label, Icons.Outlined.PlayArrow, { dialogs.play(flags, actions) }, enabled = !flags.busy, secondary = flags.playAnyway)
            }
        }
        else -> null
    }
}

/** What takes the whole width above the main action: the steps of an install, patch or update going on, or why an install failed. Null when there is none. */
@Composable
internal fun gameBanner(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, dialogs: GameDialogsState): (@Composable () -> Unit)? {
    val install = content.install
    val running = content.repatch as? Repatch.Running
    val installing = !flags.gone && (install is InstallState.Queued || install is InstallState.ExtraContent || install is InstallState.Downloading ||
        install is InstallState.Patching || install is InstallState.Finishing || install is InstallState.Installing)
    val failed = (install as? InstallState.Failed)?.takeIf { !flags.gone }
    if (!installing && failed == null && running == null) return null
    return {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
            if (installing) GameInstallCard(
                state = install,
                speedUnit = side.speedUnit,
                extras = side.extras,
                onCancel = actions.onCancel.takeIf { install !is InstallState.Patching && install !is InstallState.Finishing },
                onPause = actions.onPause.takeIf { install is InstallState.Downloading },
                // The install waits for Android's confirmation: the window can be opened again.
                onReopen = actions.onReopenConfirmation.takeIf { (install as? InstallState.Installing)?.step == InstallStep.AWAITING_CONFIRMATION },
            )
            failed?.let { FailedCard(it, side.extras, onRetry = { dialogs.install(content, side, actions) }, onDiscard = actions.onDiscard, onReport = { dialogs.report = true }) }
            if (running != null) GameInstallCard(
                state = running.asInstallState(), speedUnit = side.speedUnit, extras = emptyList(),
                // A patch waits for Android's confirmation like an install does, and the window is easily missed: it is offered again here. A window the player closed
                // left nothing behind, so the install can be given up as well instead of staying on the page for good.
                onCancel = actions.onCancel.takeIf { running.waitingForConfirmation },
                onReopen = actions.onReopenConfirmation.takeIf { running.step == InstallStep.AWAITING_CONFIRMATION },
            )
        }
    }
}

/** Why an install failed and the way out: in the card of the install when it had started, as a message when it never did. */
@Composable
private fun FailedCard(failed: InstallState.Failed, extras: List<ExtraPlanItem>, onRetry: () -> Unit, onDiscard: () -> Unit, onReport: () -> Unit) {
    val context = LocalContext.current
    val error = failed.error
    val stage = failed.stage
    val buttons: @Composable () -> Unit = {
        val height = if (stage == null) Dimens.Control else PanelButtonHeight
        if ((error == InstallError.ExpansionStoragePermission || error == InstallError.ExpansionFiles) && ExpansionStorageAccess.offered(context)) {
            PillButton(stringResource(app.gameport.core.designsystem.R.string.game_error_expansion_storage_open), Icons.Filled.Settings, { ExpansionStorageAccess.openSettings(context) }, height = height)
        }
        PillButton(stringResource(R.string.game_retry), Icons.Filled.Refresh, onRetry, kind = ButtonKind.PRIMARY, height = height)
        // Removes whatever was downloaded, so a failed attempt never has to keep gigabytes.
        PillButton(stringResource(R.string.game_discard), Icons.Filled.Delete, onDiscard, kind = ButtonKind.DESTRUCTIVE, height = height)
        // Not offered when the player can put it right at once (space, sign-in, connection): the message says what to do.
        if (error.reportable) PillButton(stringResource(R.string.report_open), Icons.Filled.BugReport, onReport, height = height)
    }
    if (stage == null) NoticeBlock(listOf(NoticeLine(text = installErrorText(error), dot = DangerRed, actions = lineActions(ownLine = true, buttons))), blocking = true)
    else GameFailedCard(stage, extras, installErrorText(error), buttons)
}
