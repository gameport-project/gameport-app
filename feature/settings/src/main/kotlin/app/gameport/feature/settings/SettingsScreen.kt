package app.gameport.feature.settings

import androidx.compose.foundation.rememberScrollState
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.model.AccentPresets
import app.gameport.core.model.BackdropPresets
import kotlinx.coroutines.launch

/** A full settings page: categories on the left, the selected one on the right. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenGame: (Int) -> Unit = {}, startOnUpdates: Boolean = false, startOnAppearance: Boolean = false, viewModel: SettingsViewModel = hiltViewModel()) {
    val speedUnit by viewModel.speedUnit.collectAsStateWithLifecycle()
    val accountName by viewModel.accountName.collectAsStateWithLifecycle()
    val playerDefaults by viewModel.playerDefaults.collectAsStateWithLifecycle()
    val display by viewModel.display.collectAsStateWithLifecycle()
    val countPlaytime by viewModel.countPlaytimeOnSteam.collectAsStateWithLifecycle()
    val freeMemory by viewModel.freeMemoryBeforeLaunch.collectAsStateWithLifecycle()
    val sendAchievements by viewModel.sendAchievementsToSteam.collectAsStateWithLifecycle()
    val shareVerdicts by viewModel.shareVerdicts.collectAsStateWithLifecycle()
    val returnMode by viewModel.returnMode.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val updateBlocker by viewModel.updateBlocker.collectAsStateWithLifecycle(null)
    val checkHours by viewModel.updateCheckHours.collectAsStateWithLifecycle()
    val hasPorts by viewModel.hasPorts.collectAsStateWithLifecycle()
    val portCheckHours by viewModel.portUpdateCheckHours.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? Activity
    // The window of "patch all", opened by its button; closing it stops nothing.
    var patchWindow by rememberSaveable { mutableStateOf(false) }
    // The settings open on their first category; the notice of a new version asks for the Updates category.
    var category by rememberSaveable { mutableStateOf(if (startOnUpdates) Category.UPDATES else if (startOnAppearance) Category.APPEARANCE else Category.ACCOUNT) }
    // The games are measured again each time their page opens.
    androidx.compose.runtime.LaunchedEffect(category) { if (category == Category.MANAGE) viewModel.refreshManage() }
    // The tour of the settings acts out two of the pages: it opens Appearance and tries a few colours, then puts back the ones the player had.
    val shownDisplay = display
    app.gameport.core.designsystem.shell.TourDemo(TourIds.DEMO_SETTINGS_LOOK) {
        try {
            tap(TourIds.SETTINGS_APPEARANCE_ITEM)
            category = Category.APPEARANCE
            kotlinx.coroutines.delay(1_800)
            BackdropPresets.pairs.drop(1).take(2).forEach { (start, end) ->
                viewModel.onDisplayChanged { it.copy(gradientStart = start, gradientEnd = end) }
                kotlinx.coroutines.delay(1_500)
            }
            AccentPresets.colors.drop(1).take(2).forEach { colour ->
                viewModel.onDisplayChanged { it.copy(accent = colour) }
                kotlinx.coroutines.delay(1_300)
            }
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                viewModel.onDisplayChanged { it.copy(gradientStart = shownDisplay.gradientStart, gradientEnd = shownDisplay.gradientEnd, accent = shownDisplay.accent) }
            }
        }
    }
    app.gameport.core.designsystem.shell.TourDemo(TourIds.DEMO_SETTINGS_HELP) {
        tap(TourIds.SETTINGS_HELP_ITEM)
        category = Category.HELP
        kotlinx.coroutines.delay(2_000)
    }

    val entries = Category.entries.filter { (it != Category.GAMES && it != Category.PERFORMANCE) || viewModel.isHeadset }
    val pageScroll = rememberScrollState()
    val pageScope = rememberCoroutineScope()
    SettingsLayout(entries, category, { category = it }, onBack, pageScroll) {
        val patchAll = viewModel.patchAll.collectAsStateWithLifecycle().value
        when (category) {
            Category.ACCOUNT -> AccountSection(accountName, offline, viewModel::onOfflineModeChanged, countPlaytime, viewModel::onCountPlaytimeOnSteamChanged, sendAchievements, viewModel::onSendAchievementsToSteamChanged, shareVerdicts, viewModel::onShareVerdictsChanged, returnMode, viewModel::onReturnModeChanged, viewModel::onRefreshLibrary, viewModel::onSignOut, viewModel.isHeadset)
            Category.DOWNLOADS -> DownloadsSection(speedUnit, viewModel::onSpeedUnitSelected, viewModel.downloadRegionId.collectAsStateWithLifecycle().value, viewModel::onDownloadRegionSelected, viewModel.downloadsAtOnce.collectAsStateWithLifecycle().value, viewModel::onDownloadsAtOnceChanged)
            Category.APPEARANCE -> AppearanceSection(display, viewModel::onDisplayChanged)
            Category.HOME -> HomeSection(display, viewModel.isHeadset, hasPorts, viewModel::onDisplayChanged)
            Category.LANGUAGE -> LanguageSection(language) { chosen ->
                viewModel.onLanguageSelected(chosen)
                // The texts are read again in the new language.
                activity?.recreate()
            }
            Category.UPDATES -> {
                UpdatesSection(
                    viewModel.installedVersion, updateState, updateBlocker, viewModel.canUpdateInPlace,
                    checkHours, viewModel::onUpdateCheckHoursChanged, hasPorts, portCheckHours, viewModel::onPortUpdateCheckHoursChanged, viewModel::onCheckForUpdate, viewModel::onUpdate,
                    onNotesFocused = { pageScope.launch { pageScroll.animateScrollTo(0) } },
                )
                if (hasPorts) PortListRow(viewModel.portList.collectAsStateWithLifecycle().value, viewModel::onRefreshPortList)
                PatchAllRow(patchAll) {
                    if (!patchAll.running) viewModel.onPatchAll()
                    patchWindow = true
                }
            }
            Category.MANAGE -> ManageGamesSection(
                state = viewModel.manage.collectAsStateWithLifecycle().value,
                onOpenGame = onOpenGame,
                onUpdate = viewModel::onUpdateGames,
                onPatch = { ids -> viewModel.onPatchGames(ids); patchWindow = true },
                onUninstall = viewModel::onUninstallGames,
                onDiscard = viewModel::onDiscardUnfinished,
            )
            Category.GAMES -> {
                GamesSection(playerDefaults.heightCm, viewModel::onDefaultHeightChanged)
                ReturnSetting(returnMode, viewModel::onReturnModeChanged)
                if (viewModel.showDisguise) DisguiseSection(
                    always = viewModel.alwaysDisguise.collectAsStateWithLifecycle().value,
                    onAlwaysChanged = viewModel::onAlwaysDisguiseChanged,
                    games = viewModel.gamesToDisguise.collectAsStateWithLifecycle().value,
                    run = patchAll,
                    onMove = { ids -> viewModel.onDisguiseGames(ids); patchWindow = true },
                    onShowRun = { patchWindow = true },
                )
            }
            Category.PERFORMANCE -> PerformanceSection(freeMemory, viewModel::onFreeMemoryBeforeLaunchChanged, playerDefaults, viewModel.platformId, viewModel::onDefaultSharpeningChosen, viewModel::onDefaultSharpenAreaChosen)
            Category.HIDDEN -> HiddenSection(viewModel.hiddenGames.collectAsStateWithLifecycle().value, viewModel::onShowAgain)
            Category.HELP -> HelpSection(viewModel::onStartCompleteTour, viewModel::onStartTour, viewModel::onShowFeatures)
            Category.INCOMPATIBLE -> IncompatibleSection(
                viewModel.incompatibleGames.collectAsStateWithLifecycle().value,
                viewModel.showIncompatible.collectAsStateWithLifecycle().value,
                viewModel::onShowIncompatibleChanged,
            )
        }
        // The window of a run that patches games, whichever page started it: Updates (all) or Manage games (the chosen ones).
        if (patchWindow) {
            patchAll.progress?.let { progress ->
                app.gameport.core.designsystem.component.PatchAllDialog(
                    state = progress,
                    names = viewModel.gameNames.collectAsStateWithLifecycle().value,
                    onClose = {
                        patchWindow = false
                        if (progress.finished) viewModel.onClosePatchAll()
                    },
                    onStop = viewModel::onStopPatchAll,
                )
            }
        }
    }
}
