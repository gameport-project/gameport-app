package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import app.gameport.core.designsystem.component.horizontalScrollWithFade
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.layout.PageColumn
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.InstallState
import app.gameport.core.model.LaunchOptions
import app.gameport.core.model.UpdateChannels

/** Settings of one game, opened from the gear on its page. */
@Composable
fun GameSettingsScreen(onBack: () -> Unit, viewModel: GameSettingsViewModel = hiltViewModel()) {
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
    // What the page has to show, as categories like the application's settings: only those that mean something for this game now.
    val available = buildList {
        if (installedNow || installState is InstallState.Patching || installState is InstallState.Installing) add(GameCategory.PATCH)
        if (installedNow) add(GameCategory.PERMISSIONS)
        if (installedNow && !extraContent.isEmpty) add(GameCategory.EXTRA)
        // Only when Steam has a channel other than the normal one with an Android build: otherwise there is nothing to tell.
        if (UpdateChannels.hasOthers(channels)) add(GameCategory.CHANNELS)
        if (LaunchOptions.offered(launchOptions, listedArguments).isNotEmpty()) add(GameCategory.LAUNCH)
        if (viewModel.isHeadset && isVrGame) add(GameCategory.COMFORT)
        // Only for a game that is on the device: its libraries are read from the installed files.
        if (installedNow) add(GameCategory.LIBRARIES)
        if (installedNow && viewModel.offersGraphicsCache) add(GameCategory.GRAPHICS_CACHE)
        if (installedNow) add(GameCategory.UNINSTALL)
    }
    var chosen by rememberSaveable { mutableStateOf<String?>(if (viewModel.opensOnComfort) GameCategory.COMFORT.name else null) }
    val category = available.firstOrNull { it.name == chosen } ?: available.firstOrNull()

    SubPage(stringResource(R.string.game_settings_title), gameName, onBack, mark = { MarkTile(Icons.Filled.Settings) }) {
        if (category == null) {
            Text(stringResource(R.string.game_settings_nothing), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SubPage
        }
        val page: @Composable () -> Unit = {
            when (category) {
                GameCategory.GRAPHICS_CACHE -> GraphicsCacheSettings(graphicsCacheRequested, viewModel::onClearGraphicsCache)
                GameCategory.PATCH -> PatchSettings(installState !is InstallState.Installed, patchRemoved, patchOutdated, viewModel::onRepatch) { confirmingRemoval = true }
                GameCategory.PERMISSIONS -> PermissionSettings(viewModel::appSettingsIntent)
                GameCategory.EXTRA -> ExtraContentSection(extraContent, viewModel::onInstallDlc, viewModel::onRemoveDlc, viewModel::onDismissDlcError)
                GameCategory.CHANNELS -> ChannelsSection(channels, inUse = channelInUse, onUse = { pendingChannel = it })
                GameCategory.LAUNCH -> LaunchArgumentsSection(
                    options = LaunchOptions.offered(launchOptions, listedArguments),
                    listed = listedArguments != null,
                    picked = settings.launchArguments,
                    effective = LaunchOptions.effective(launchOptions, settings.launchArguments, listedArguments, isVrGame && viewModel.isHeadset).toSet(),
                    onPicked = viewModel::onLaunchArgumentsChanged,
                )
                GameCategory.LIBRARIES -> LibrariesSection(
                    state = librarySend,
                    savedName = discordName,
                    onAsk = viewModel::onAskLibraries,
                    onSend = viewModel::onSendLibraries,
                    onClose = viewModel::onCloseLibraries,
                )
                GameCategory.UNINSTALL -> UninstallSettings { confirmingUninstall = true }
                GameCategory.COMFORT -> ComfortSettings(settings, defaults, viewModel::onSeatedChanged, viewModel::onHeightChanged, viewModel::onUseGlobalConfiguration)
            }
        }
        // A wide window has the categories on the left; a narrow one has them in a row above the page.
        if (windowSize().compact) {
            Row(Modifier.fillMaxWidth().padding(bottom = Dimens.BlockGap).horizontalScrollWithFade(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEach { entry -> GameCategoryItem(entry, entry == category) { chosen = entry.name } }
            }
            PageColumn { page() }
        } else {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Dimens.PageSide)) {
                Column(Modifier.width(220.dp).verticalScroll(rememberScrollState()).padding(bottom = Dimens.PageBottom), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    available.forEach { entry -> GameCategoryItem(entry, entry == category, Modifier.fillMaxWidth()) { chosen = entry.name } }
                }
                Column(Modifier.weight(1f)) { PageColumn { page() } }
            }
        }
    }
}
