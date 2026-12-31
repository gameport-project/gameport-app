package app.gameport.feature.game

import app.gameport.core.model.AchievementList
import app.gameport.core.model.AppMedia
import app.gameport.core.model.CompatReports
import app.gameport.core.model.DisplaySettings
import app.gameport.core.model.ExtraPlanItem
import app.gameport.core.model.GameNotice
import app.gameport.core.model.PlayerRequest
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.SteamConnection
import app.gameport.core.model.UpdateChannels

/** What the page of a game shows besides the state of the game itself. */
internal data class GameSide(
    val speedUnit: SpeedUnit,
    val connection: SteamConnection = SteamConnection.ONLINE,
    val report: ReportActions = ReportActions.None,
    val troubleshoot: TroubleshootActions = TroubleshootActions(),
    val achievements: AchievementList? = null,
    val artworkHeight: Int = DisplaySettings.DEFAULT_GAME_ARTWORK_HEIGHT,
    /** The extra content chosen for the install that is going, shown in its card. */
    val extras: List<ExtraPlanItem> = emptyList(),
    val media: AppMedia? = null,
    /** The channel (branch) of Steam the game is fetched from. */
    val channelInUse: String = UpdateChannels.NORMAL,
    /** What the relay lists for the game, line by line. */
    val compatReports: CompatReports? = null,
    /** The card that asks whether the controls worked, once a run with the player's own mapping ended. */
    val controllerFeedback: ControllerFeedbackAsk = ControllerFeedbackAsk(),
    /** The messages of the game (kept in the relay, apart from its compatibility): on its page, told or not. */
    val notices: List<GameNotice> = emptyList(),
    /** The developer's requests to the player about this game, shown as plain text. */
    val playerRequests: List<PlayerRequest> = emptyList(),
    val savesAsk: SavesAsk = SavesAsk(),
    val storeDisguise: Boolean = false,
    /** What the page shows besides the state of the game. */
    val page: GamePageExtras = GamePageExtras(),
    val contentActions: ContentActions = ContentActions(),
)

/** What the page of a game can ask for. */
internal class GameActions(
    val onBack: () -> Unit,
    val onOpenSteamSettings: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenSaves: () -> Unit = {},
    val onOpenControllers: () -> Unit = {},
    val onOpenCompat: () -> Unit = {},
    val onOpenComfort: () -> Unit = {},
    val onOpenPerformance: () -> Unit = {},
    val onOpenAchievements: () -> Unit = {},
    val onOpenWorkshop: () -> Unit = {},
    val onOpenStore: () -> Unit = {},
    val onFamilyChosen: (Long) -> Unit = {},
    val onActivateFrame: () -> Unit = {},
    val onRepair: () -> Unit = {},
    val onReinstallWorks: () -> Unit = {},
    val onControllersRead: () -> Unit = {},
    val onReinstallFromScratch: () -> Unit = {},
    val onToggleFavorite: () -> Unit = {},
    val onSetHidden: (Boolean) -> Unit = {},
    val onInstall: (Set<Int>?) -> Unit = {},
    val onChannelChosen: (String) -> Unit = {},
    val onCancel: () -> Unit = {},
    val onReopenConfirmation: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onVersionChosen: (String?) -> Unit = {},
    val onDuplicateChosen: (Boolean) -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onUninstall: () -> Unit = {},
    val onPlay: () -> Unit = {},
    val onOpenPermissions: () -> Unit = {},
    val onResolveConflict: () -> Unit = {},
    val onRepatch: () -> Unit = {},
    val onReinstallRenamed: () -> Unit = {},
    val onTurnOffPerformance: () -> Unit = {},
    val onUpdate: () -> Unit = {},
    val onCompatNoticeSeen: () -> Unit = {},
    val onCompatDetailsOpened: () -> Unit = {},
    val onRequestUnderstood: (Int) -> Unit = {},
    val onRequestCannotTest: (Int) -> Unit = {},
)
