package app.gameport.feature.game

import app.gameport.core.designsystem.shell.PlainBackdrop
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.layout.PageColumn
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.model.InstallState
import app.gameport.core.model.LaunchOptions
import app.gameport.core.model.UpdateChannels

/** Settings of one game, opened from the gear on its page. */
@Composable
fun GameSettingsScreen(onBack: () -> Unit, viewModel: GameSettingsViewModel = hiltViewModel()) {
    PlainBackdrop()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val defaults by viewModel.defaults.collectAsStateWithLifecycle()
    val gameName by viewModel.gameName.collectAsStateWithLifecycle()
    val isVrGame by viewModel.isVrGame.collectAsStateWithLifecycle()
    val patchOutdated by viewModel.patchOutdated.collectAsStateWithLifecycle()
    val installState by viewModel.installState.collectAsStateWithLifecycle()
    val patchRemoved by viewModel.patchRemoved.collectAsStateWithLifecycle()
    val launchOptions by viewModel.launchOptions.collectAsStateWithLifecycle()
    val listedArguments by viewModel.listedArguments.collectAsStateWithLifecycle()
    val extraContent by viewModel.extraContent.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val channelInUse by viewModel.channelInUse.collectAsStateWithLifecycle()
    val librarySend by viewModel.librarySend.collectAsStateWithLifecycle()
    val graphicsCacheRequested by viewModel.graphicsCacheRequested.collectAsStateWithLifecycle()
    val discordName by viewModel.discordName.collectAsStateWithLifecycle()
    var pendingChannel by remember { mutableStateOf<String?>(null) }
    pendingChannel?.let { name ->
        ConfirmDialog(
            title = stringResource(R.string.game_settings_channel_use_title, name),
            text = stringResource(R.string.game_settings_channel_use_confirm),
            confirmLabel = stringResource(R.string.game_settings_channel_use),
            confirmIcon = Icons.Filled.Refresh,
            dismissLabel = stringResource(R.string.game_settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { pendingChannel = null; viewModel.onUseChannel(name) },
            onDismiss = { pendingChannel = null },
        )
    }
    var confirmingRemoval by remember { mutableStateOf(false) }
    if (confirmingRemoval) {
        ConfirmDialog(
            title = stringResource(R.string.game_settings_remove_patch),
            text = stringResource(R.string.game_settings_remove_patch_confirm),
            confirmLabel = stringResource(R.string.game_settings_remove_patch),
            confirmIcon = Icons.Filled.Delete,
            dismissLabel = stringResource(R.string.game_settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { confirmingRemoval = false; viewModel.onRemovePatch() },
            onDismiss = { confirmingRemoval = false },
            danger = true,
        )
    }
    var confirmingUninstall by remember { mutableStateOf(false) }
    if (confirmingUninstall) {
        ConfirmDialog(
            title = stringResource(R.string.game_settings_uninstall_title, gameName),
            text = stringResource(R.string.game_settings_uninstall_confirm),
            confirmLabel = stringResource(R.string.game_settings_uninstall),
            confirmIcon = Icons.Filled.Delete,
            dismissLabel = stringResource(R.string.game_settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { confirmingUninstall = false; viewModel.onUninstall(); onBack() },
            onDismiss = { confirmingUninstall = false },
            danger = true,
        )
    }

    val installedNow = installState is InstallState.Installed
    // Only what means something for this game now.
    val patching = installedNow || installState is InstallState.Patching || installState is InstallState.Installing
    val launchable = LaunchOptions.offered(launchOptions, listedArguments)
    val comfort = viewModel.isHeadset && isVrGame
    // Only when Steam has a channel other than the normal one with an Android build: otherwise there is nothing to tell.
    val otherChannels = UpdateChannels.hasOthers(channels)
    val content = installedNow && !extraContent.isEmpty
    val available = buildList {
        if (comfort) add(GameSection.COMFORT)
        if (launchable.isNotEmpty()) add(GameSection.START)
        if (otherChannels) add(GameSection.CHANNELS)
        if (content) add(GameSection.EXTRA)
        if (patching) add(GameSection.PATCH)
        // Only for a game that is on the device: its permissions, libraries and files are those of the installed copy.
        if (installedNow) add(GameSection.DEVICE)
    }

    SubPage(stringResource(R.string.game_settings_title), gameName, onBack, mark = { MarkTile(Icons.Filled.Settings) }) {
        if (available.isEmpty()) {
            Text(stringResource(R.string.game_settings_nothing), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SubPage
        }
        // One page: the comfort options, what a link from elsewhere in the app opens it for, come first.
        PageColumn(gap = 8.dp) {
            available.forEach { section ->
                SectionLabel(section)
                when (section) {
                    GameSection.COMFORT -> ComfortSettings(settings, defaults, viewModel::onSeatedChanged, viewModel::onHeightChanged, viewModel::onUseGlobalConfiguration)
                    GameSection.START -> LaunchArgumentsSection(
                        options = launchable,
                        listed = listedArguments != null,
                        picked = settings.launchArguments,
                        effective = LaunchOptions.effective(launchOptions, settings.launchArguments, listedArguments, comfort).toSet(),
                        onPicked = viewModel::onLaunchArgumentsChanged,
                    )
                    GameSection.CHANNELS -> ChannelsSection(channels, inUse = channelInUse, onUse = { pendingChannel = it })
                    GameSection.EXTRA -> ExtraContentSection(extraContent, viewModel::onInstallDlc, viewModel::onRemoveDlc, viewModel::onDismissDlcError)
                    GameSection.PATCH -> PatchSettings(installState !is InstallState.Installed, patchRemoved, patchOutdated, viewModel::onRepatch) { confirmingRemoval = true }
                    GameSection.DEVICE -> {
                        PermissionSettings(viewModel::appSettingsIntent)
                        UninstallSettings { confirmingUninstall = true }
                        if (viewModel.offersGraphicsCache) GraphicsCacheSettings(graphicsCacheRequested, viewModel::onClearGraphicsCache)
                        LibrariesSection(
                            state = librarySend,
                            savedName = discordName,
                            onAsk = viewModel::onAskLibraries,
                            onSend = viewModel::onSendLibraries,
                            onClose = viewModel::onCloseLibraries,
                        )
                    }
                }
            }
        }
    }
}
