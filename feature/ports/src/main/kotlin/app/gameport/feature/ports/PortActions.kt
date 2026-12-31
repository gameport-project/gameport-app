package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortEntry
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.MainActionButton
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.component.portErrorText
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.install.SharedStorageAccess
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState

/** As tall as the main action beside them. */
private val SIDE_HEIGHT = 56.dp

/** The one thing to do, under the cover. A failed install offers what is missing, and always to give up. */
@Composable
internal fun PortMainAction(ui: PortUi, entry: PortEntry, actions: PortPageActions) {
    val state = ui.install
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            state is PortInstallState.Failed -> {
                when (state.error) {
                    // What is missing is one tap away: the account, or the permission.
                    PortError.NOT_SIGNED_IN -> MainActionButton(stringResource(R.string.port_sign_in), Icons.Filled.Key, actions.onSignIn)
                    PortError.NEEDS_STORAGE_ACCESS -> MainActionButton(
                        stringResource(if (SharedStorageAccess.usesPermission()) R.string.port_allow_storage else R.string.port_allow_files),
                        Icons.Filled.FolderOpen,
                        actions.onAllowFiles,
                    )
                    // Another folder has to be chosen, or nothing can be done from here.
                    PortError.NOT_INSTALLABLE, PortError.MANUAL_NOT_FOUND, PortError.MANUAL_OVERLAP -> Unit
                    else -> MainActionButton(stringResource(R.string.port_retry), Icons.Filled.Refresh, actions.onRetry)
                }
                PillButton(stringResource(R.string.port_cancel), Icons.Filled.Close, actions.onDismissError, Modifier.fillMaxWidth().focusRing(Shapes.Pill), height = TOUCH)
            }
            // Playable: the port is there and so are the games it needs. Otherwise the same button does what is missing, in the order it must be done.
            // Without the files only the player can bring it is not said to be playable, and can still be opened: several choose them inside.
            ui.canOpen -> if (ui.ready) {
                MainActionButton(stringResource(R.string.port_play), Icons.Filled.PlayArrow, actions.onPlay)
            } else {
                MainActionButton(stringResource(R.string.port_open), Icons.AutoMirrored.Filled.OpenInNew, actions.onPlay)
            }
            else -> MainActionButton(stringResource(R.string.port_install), Icons.Filled.Download, actions.onInstall, enabled = entry.installable)
        }
    }
}

/** Beside the main action: the other commands, and under them what the page has to say. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortBesideActions(ui: PortUi, entry: PortEntry, gameLanguage: String, actions: PortPageActions) {
    val state = ui.install
    val manifest = entry.manifest
    // While an install runs or has failed, only what it offers is shown.
    val idle = state == null
    val repo = manifest.links.repo.takeIf { idle }
    // The language of the voices and texts of the games downloaded from Steam: only where there is something to download.
    val language = idle && manifest.data?.sources.orEmpty().any { it.type == "steam" }
    val installedCommands = idle && ui.canOpen
    val lines = buildList {
        if (state is PortInstallState.Failed) add(NoticeLine(portErrorText(state), dot = DangerRed))
        if (idle && !ui.canOpen && !entry.installable && !entry.withdrawn) add(NoticeLine(stringResource(R.string.port_not_installable_reason)))
        if (entry.withdrawn) add(NoticeLine(stringResource(R.string.port_withdrawn)))
    }
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
        if (installedCommands || repo != null || language) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Says what it brings: the voices only, or a newer version.
                if (installedCommands && ui.update.any) {
                    val voices = !ui.update.app && ui.update.voices.containsAll(ui.update.games)
                    PillButton(
                        stringResource(if (voices) R.string.port_update_voices else R.string.port_update),
                        Icons.Filled.Download,
                        actions.onUpdate,
                        Modifier.focusRing(Shapes.Pill),
                        height = SIDE_HEIGHT,
                    )
                }
                if (repo != null) {
                    PillButton(stringResource(R.string.port_github), GithubIcon, { actions.onOpenRepository(repo) }, Modifier.focusRing(Shapes.Pill), height = SIDE_HEIGHT)
                }
                if (language) LanguageButton(gameLanguage, actions.onGameLanguage, SIDE_HEIGHT)
                if (installedCommands) {
                    CircleButton(
                        Icons.Filled.Delete,
                        stringResource(R.string.port_uninstall),
                        actions.onUninstall,
                        Modifier.focusRing(Shapes.Pill),
                        kind = ButtonKind.DESTRUCTIVE,
                        size = SIDE_HEIGHT,
                    )
                }
            }
        }
        NoticeBlock(lines, blocking = state is PortInstallState.Failed)
    }
}
