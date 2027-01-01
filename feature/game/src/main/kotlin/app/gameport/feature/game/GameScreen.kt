package app.gameport.feature.game

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ConnectionNotice
import app.gameport.core.designsystem.shell.HeaderBack
import app.gameport.core.designsystem.theme.Dimens

@Composable
fun GameScreen(onBack: () -> Unit, onOpenSteamPage: (String, String) -> Unit, onOpenSettings: () -> Unit, onOpenSaves: () -> Unit, onOpenControllers: () -> Unit, onOpenCompat: () -> Unit, onOpenPerformance: () -> Unit, onOpenComfort: () -> Unit, onOpenAchievements: () -> Unit, onOpenSteamSettings: () -> Unit, onOpenWorkshop: () -> Unit = {}, onOpenStore: () -> Unit = {}, header: GameHeaderLink = GameHeaderLink(), viewModel: GameViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pageViewModel: GamePageExtrasViewModel = hiltViewModel()
    val page by pageViewModel.extras.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val speedUnit by viewModel.speedUnit.collectAsStateWithLifecycle()
    val achievements by viewModel.achievements.collectAsStateWithLifecycle()
    val artworkHeight by viewModel.artworkHeight.collectAsStateWithLifecycle()
    var explainingStorage by remember { mutableStateOf(false) }
    // Permissions are granted in the system's settings: check again when the player comes back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshIssues()
        viewModel.refreshPlaytime()
    }
    val openPermissions = {
        viewModel.onPermissionsOpened()
        viewModel.appSettingsIntent()?.let { runCatching { context.startActivity(it) } }
        Unit
    }
    val launch = { viewModel.launchIntent()?.let(context::startActivity); Unit }
    // The message of this game (kept in the relay, apart from its compatibility) that the player has not been told yet comes first: the game starts when they say they understood it.
    // It stays on the page after.
    val notices by viewModel.notices.collectAsStateWithLifecycle()
    val pendingNotices by viewModel.pendingNotices.collectAsStateWithLifecycle()
    val playerRequests by viewModel.playerRequestCards.collectAsStateWithLifecycle()
    var showingNotice by remember { mutableStateOf(false) }
    val play = { if (pendingNotices.isNotEmpty()) showingNotice = true else launch() }
    pendingNotices.takeIf { showingNotice && it.isNotEmpty() }?.let { pending ->
        NoticesDialog(pending, onUnderstood = { showingNotice = false; viewModel.onNoticeAcknowledged(); launch() }, onDismiss = { showingNotice = false })
    }
    if (explainingStorage) {
        StorageAccessDialog(
            onPlayAnyway = { explainingStorage = false; viewModel.onPlayWithoutStorageAccess(); play() },
            onOpen = { explainingStorage = false; openPermissions() },
            onDismiss = { explainingStorage = false },
        )
    }
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val suspicion by viewModel.suspicion.collectAsStateWithLifecycle()
    val reportProgress by viewModel.reportProgress.collectAsStateWithLifecycle()
    val shownGame = (uiState as? GameUiState.Content)?.game
    val discordName by viewModel.discordName.collectAsStateWithLifecycle()
    val rateReset by viewModel.rateReset.collectAsStateWithLifecycle()
    val lastRun by viewModel.lastRun.collectAsStateWithLifecycle()
    val filesState by viewModel.filesState.collectAsStateWithLifecycle()
    val report = ReportActions(
        suspicion = suspicion,
        progress = reportProgress,
        onSend = { text, symptoms, discord, libraries, works, files -> shownGame?.let { viewModel.onSendReport(it, text, symptoms, discord, libraries, works, files) } },
        librariesPlan = { shownGame?.let { viewModel.librariesPlan(it) } },
        filesOffer = { shownGame?.let { viewModel.filesOffer(it) } },
        filesState = filesState,
        onFilesSeen = viewModel::onFilesSeen,
        onSendFiles = { paths -> shownGame?.let { viewModel.onSendFiles(it, paths) } },
        onTicket = { shownGame?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, viewModel.ticketUri(it))) } } },
        onDismissProblem = viewModel::onDismissProblem,
        onResetProgress = viewModel::onResetReport,
        discordName = discordName,
        rateReset = rateReset,
        onDismissRateReset = viewModel::onDismissRateReset,
        lastRun = lastRun,
        onCloseResolutionAdvice = viewModel::onCloseResolutionAdvice,
    )
    val side = GameSide(
        speedUnit = speedUnit,
        connection = connection,
        report = report,
        troubleshoot = TroubleshootActions(viewModel.troubleshoot.collectAsStateWithLifecycle().value, viewModel::onTroubleshoot, viewModel::onTroubleshootClose),
        achievements = achievements,
        artworkHeight = artworkHeight,
        extras = viewModel.extras.collectAsStateWithLifecycle().value,
        media = viewModel.media.collectAsStateWithLifecycle().value,
        channelInUse = viewModel.channelInUse.collectAsStateWithLifecycle().value,
        compatReports = viewModel.compatReports.collectAsStateWithLifecycle().value,
        controllerFeedback = ControllerFeedbackAsk(viewModel.controllerFeedbackAsked.collectAsStateWithLifecycle().value, viewModel::onControllerFeedback, viewModel::onControllerFeedbackLater),
        notices = notices,
        playerRequests = playerRequests,
        savesAsk = SavesAsk(viewModel.savesQuestion.collectAsStateWithLifecycle().value, viewModel::onSavesGoOn, viewModel::onSavesAskAgain, viewModel::onSavesLeave),
        storeDisguise = viewModel.storeDisguise,
        page = page,
        contentActions = ContentActions(
            install = pageViewModel::onInstallDlc,
            remove = pageViewModel::onRemoveDlc,
            dismissError = pageViewModel::onDismissDlcError,
            view = { dlc, name -> onOpenSteamPage("https://store.steampowered.com/app/$dlc", name) },
        ),
    )
    val actions = GameActions(
        onBack = onBack,
        onOpenSteamSettings = onOpenSteamSettings,
        onOpenSettings = onOpenSettings,
        onOpenSaves = onOpenSaves,
        onOpenControllers = onOpenControllers,
        onOpenCompat = onOpenCompat,
        onOpenComfort = onOpenComfort,
        onOpenPerformance = onOpenPerformance,
        onOpenAchievements = onOpenAchievements,
        onOpenWorkshop = onOpenWorkshop,
        onOpenStore = onOpenStore,
        onFamilyChosen = viewModel::onFamilyChosen,
        onActivateFrame = viewModel::onActivateFrame,
        onRepair = viewModel::onRepair,
        onReinstallWorks = viewModel::onReinstallWorks,
        onControllersRead = viewModel::onControllersNoticeRead,
        onReinstallFromScratch = viewModel::onReinstallFromScratch,
        onToggleFavorite = viewModel::onToggleFavorite,
        onSetHidden = viewModel::onSetHidden,
        onInstall = { dlc -> shownGame?.let { viewModel.onInstall(it, dlc) } },
        onChannelChosen = viewModel::onChannelChosen,
        onCancel = viewModel::onCancel,
        onReopenConfirmation = viewModel::onReopenConfirmation,
        onPause = viewModel::onPause,
        onVersionChosen = viewModel::onVersionChosen,
        onDuplicateChosen = viewModel::onDuplicateChosen,
        onDiscard = viewModel::onDiscard,
        onUninstall = viewModel::onUninstall,
        onPlay = { if (viewModel.storagePermissionBlocksPlay()) explainingStorage = true else play() },
        onOpenPermissions = openPermissions,
        onResolveConflict = { viewModel.conflictIntent()?.let { runCatching { context.startActivity(it) } }; Unit },
        onRepatch = viewModel::onRepatch,
        onReinstallRenamed = viewModel::onReinstallRenamed,
        onTurnOffPerformance = viewModel::onTurnOffPerformance,
        onUpdate = viewModel::onUpdate,
        onCompatNoticeSeen = viewModel::onCompatNoticeSeen,
        onCompatDetailsOpened = viewModel::onCompatDetailsOpened,
        onRequestUnderstood = viewModel::onRequestUnderstood,
        onRequestCannotTest = viewModel::onRequestCannotTest,
    )
    GameContent(uiState, side, actions, header)
}

@Composable
internal fun GameContent(uiState: GameUiState, side: GameSide, actions: GameActions, header: GameHeaderLink = GameHeaderLink()) {
    HeaderBack(actions.onBack)
    val connection: @Composable () -> Unit = { ConnectionNotice(side.connection, onClick = actions.onOpenSteamSettings) }
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (uiState) {
                is GameUiState.Content -> GamePage(uiState, side, actions, connection, header)
                else -> {
                    if (uiState == GameUiState.Loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
                    else Text(stringResource(R.string.game_not_found), Modifier.align(Alignment.Center))
                    Box(Modifier.align(Alignment.TopStart).padding(horizontal = Dimens.PageSide, vertical = Dimens.PageTop)) { connection() }
                }
            }
        }
    }
}
