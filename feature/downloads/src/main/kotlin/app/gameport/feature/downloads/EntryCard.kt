package app.gameport.feature.downloads

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.InstallStatusLine
import app.gameport.core.designsystem.component.InstallStepper
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WorkCard
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.component.installErrorText
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.install.ExpansionStorageAccess
import app.gameport.core.model.InstallError
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep
import app.gameport.core.model.Ownership
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.stage
import app.gameport.core.designsystem.R as DesignR

/** A game of the downloads: where it stands, and what can be done with it. One being installed shows its steps and its bar in an area of its own. */
@Composable
internal fun EntryCard(
    modifier: Modifier = Modifier,
    entry: DownloadEntry,
    speedUnit: SpeedUnit,
    updateAvailable: Boolean,
    onUpdate: () -> Unit,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onPause: () -> Unit,
    onReopenConfirmation: () -> Unit = {},
    onDiscard: () -> Unit,
    onUninstall: () -> Unit,
    onResume: () -> Unit,
    onPlay: () -> Unit,
) {
    val context = LocalContext.current
    val gone = entry.game?.ownership == Ownership.GONE
    val state = entry.state
    val working = state == InstallState.Queued || state is InstallState.Downloading || state == InstallState.Patching || state is InstallState.Installing ||
        state == InstallState.Finishing || state is InstallState.ExtraContent
    WorkCard(
        modifier = modifier,
        cover = { WorkCover(entry.game?.capsuleArt) },
        info = {
            WorkTitle(entry.game?.name ?: stringResource(R.string.downloads_unknown_game, entry.appId), onOpen)
            when (state) {
                is InstallState.ChoosingVersion -> Text(stringResource(R.string.downloads_choose_version))
                is InstallState.ChoosingDuplicate -> Text(stringResource(R.string.downloads_choose_duplicate))
                InstallState.Interrupted -> Text(stringResource(R.string.downloads_interrupted))
                is InstallState.Failed -> Text(installErrorText(state.error), color = MaterialTheme.colorScheme.error)
                is InstallState.Installed ->
                    if (gone) Text(stringResource(R.string.downloads_gone), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else if (updateAvailable) UpdatePill()
                    else Text(stringResource(R.string.downloads_installed))
                else -> Unit
            }
        },
        panel = if (working) {
            {
                // The same steps and words as on the game's page. The steps scroll sideways where the card is narrower than them, rather than being cut.
                state.stage?.let { InstallStepper(it, Modifier.horizontalScroll(rememberScrollState())) }
                InstallStatusLine(state, speedUnit)
                when (state) {
                    is InstallState.Downloading -> LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                    is InstallState.ExtraContent -> LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                    else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        } else null,
        actions = {
            when (state) {
                InstallState.Queued, is InstallState.Downloading, is InstallState.ExtraContent -> {
                    if (state is InstallState.Downloading) PillButton(stringResource(R.string.downloads_pause), Icons.Filled.Pause, onPause)
                    PillButton(stringResource(R.string.downloads_cancel), Icons.Filled.Close, onCancel, kind = ButtonKind.DESTRUCTIVE)
                }
                // In the install step: the confirmation window can be opened again, and the install given up (the download stays).
                is InstallState.Installing -> {
                    if (state.step == InstallStep.AWAITING_CONFIRMATION) PillButton(stringResource(R.string.downloads_reopen_confirmation), Icons.AutoMirrored.Filled.OpenInNew, onReopenConfirmation)
                    PillButton(stringResource(R.string.downloads_cancel), Icons.Filled.Close, onCancel, kind = ButtonKind.DESTRUCTIVE)
                }
                InstallState.Interrupted, is InstallState.Failed -> {
                    val error = (state as? InstallState.Failed)?.error
                    if ((error == InstallError.ExpansionStoragePermission || error == InstallError.ExpansionFiles) && ExpansionStorageAccess.offered(context)) {
                        PillButton(
                            stringResource(DesignR.string.game_error_expansion_storage_open), Icons.Filled.Settings,
                            { ExpansionStorageAccess.openSettings(context) }, Modifier.focusRing(Shapes.Pill),
                        )
                    }
                    if (entry.game != null && !gone) PillButton(stringResource(R.string.downloads_resume), Icons.Filled.PlayCircle, onResume, kind = ButtonKind.PRIMARY)
                    PillButton(stringResource(R.string.downloads_discard), Icons.Filled.Delete, onDiscard, kind = ButtonKind.DESTRUCTIVE)
                }
                is InstallState.Installed -> {
                    if (!gone) {
                        if (updateAvailable) PillButton(stringResource(R.string.downloads_update), Icons.Filled.Download, onUpdate)
                        PillButton(stringResource(R.string.downloads_play), Icons.Filled.PlayArrow, onPlay, kind = ButtonKind.PRIMARY)
                    }
                    UninstallButton(onUninstall)
                }
                else -> Unit
            }
        },
    )
}
