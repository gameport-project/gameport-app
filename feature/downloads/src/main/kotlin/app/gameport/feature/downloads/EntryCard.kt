package app.gameport.feature.downloads

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.gameport.core.designsystem.component.GameInstallCard
import app.gameport.core.designsystem.component.StateChip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WorkCard
import app.gameport.core.designsystem.component.installErrorText
import app.gameport.core.install.ExpansionStorageAccess
import app.gameport.core.model.InstallError
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep
import app.gameport.core.model.Ownership
import app.gameport.core.model.SpeedUnit
import app.gameport.core.designsystem.R as DesignR

/** A game of the downloads: where it stands, and what can be done with it. One being installed shows its steps and its bar in an area of its own. */
@Composable
internal fun EntryCard(
    modifier: Modifier = Modifier,
    entry: DownloadEntry,
    speedUnit: SpeedUnit,
    updateAvailable: Boolean,
    size: String? = null,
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
                is InstallState.ChoosingVersion -> Quiet(stringResource(R.string.downloads_choose_version))
                is InstallState.ChoosingDuplicate -> Quiet(stringResource(R.string.downloads_choose_duplicate))
                InstallState.Interrupted -> Quiet(stringResource(R.string.downloads_interrupted))
                is InstallState.Failed -> Quiet(installErrorText(state.error), MaterialTheme.colorScheme.error)
                is InstallState.Installed ->
                    Quiet(listOfNotNull(stringResource(if (gone) R.string.downloads_gone else R.string.downloads_installed), size).joinToString(" · "))
                else -> Unit
            }
        },
        below = if (working) {
            {
                // The same card as on the game's page.
                GameInstallCard(
                    state, speedUnit, emptyList(),
                    onCancel = onCancel.takeIf { state !is InstallState.Installing || state.step != InstallStep.WORKING },
                    onPause = onPause.takeIf { state is InstallState.Downloading },
                    onReopen = onReopenConfirmation.takeIf { state is InstallState.Installing && state.step == InstallStep.AWAITING_CONFIRMATION },
                    pauseShown = state is InstallState.Downloading,
                )
            }
        } else null,
        actions = {
            if (working) StateChip(stringResource(R.string.downloads_in_progress), Color.White, icon = Icons.Filled.Download)
            when (state) {
                InstallState.Interrupted, is InstallState.Failed -> {
                    val error = (state as? InstallState.Failed)?.error
                    if ((error == InstallError.ExpansionStoragePermission || error == InstallError.ExpansionFiles) && ExpansionStorageAccess.offered(context)) {
                        PillButton(
                            stringResource(DesignR.string.game_error_expansion_storage_open), Icons.Filled.Settings,
                            { ExpansionStorageAccess.openSettings(context) }, Modifier,
                        )
                    }
                    if (entry.game != null && !gone) PillButton(stringResource(R.string.downloads_resume), Icons.Filled.PlayCircle, onResume, kind = ButtonKind.PRIMARY)
                    PillButton(stringResource(R.string.downloads_discard), Icons.Filled.Delete, onDiscard, kind = ButtonKind.DESTRUCTIVE)
                }
                is InstallState.Installed -> {
                    if (!gone) {
                        if (updateAvailable) UpdatePill()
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
