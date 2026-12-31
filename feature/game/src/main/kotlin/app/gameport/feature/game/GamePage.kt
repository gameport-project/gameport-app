package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.component.MediaThumbs
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import app.gameport.core.designsystem.layout.DetailPage
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.model.GameIssue
import app.gameport.core.model.InstallState
import app.gameport.core.model.Ownership
import app.gameport.core.model.UpdateChannels

/** What the state of the game asks of the page, worked out once for every block of it. */
internal class GameFlags(content: GameUiState.Content, channelInUse: String) {
    val game = content.game
    val install = content.install
    val issues = content.issues
    val repatch = content.repatch
    val installed = install is InstallState.Installed

    /** No licence any more (refunded, no longer shared): the page stays the page of the game, with no way to play, and a message that offers the uninstall. */
    val gone = game.ownership == Ownership.GONE
    val busy = repatch is Repatch.Running

    /** What waits for the game when Play is pressed: a new version or a newer patch (not while one of them is going on). */
    val updatePending = GameIssue.UpdateAvailable in issues && repatch == Repatch.None
    val patchPending = GameIssue.PatchOutdated in issues && repatch == Repatch.None

    /** A game this device refused to start: Play is held back, and a message offers to install it again under a name the device accepts. */
    val refused = GameIssue.RefusedByDevice in issues && installed && repatch == Repatch.None

    /** A game that says some of its large files are missing: the repair is offered first, in a message, and Play goes into it. */
    val expansionMissing = issues.filterIsInstance<GameIssue.ExpansionMissing>().firstOrNull()?.takeIf { installed && repatch == Repatch.None }
    val otherGamePort = (install as? InstallState.Installed)?.otherGamePort
    val playChannel = channelInUse.takeIf { name -> name != UpdateChannels.NORMAL && game.androidBuild?.channels?.any { it.name == name } == true }
    val canPlayHere = expansionMissing == null && !refused && installed && otherGamePort == null

    /** A game on the list of incompatible games that is installed anyway: its button says "Play anyway". */
    val playAnyway = content.incompatible != null && canPlayHere
}

@Composable
internal fun GamePage(content: GameUiState.Content, side: GameSide, actions: GameActions, connection: @Composable () -> Unit) {
    val flags = GameFlags(content, side.channelInUse)
    val scroll = rememberScrollState()
    var actionsOpen by rememberSaveable { mutableStateOf(false) }
    // The card of the notifications: open when the page opens, closed from its cross or from the bell, opened again from the bell. Where the bell is says where its arrow points.
    var notesShown by rememberSaveable { mutableStateOf(true) }
    var bellCenter by remember { mutableStateOf(0f) }
    val compatOpen = rememberSaveable { mutableStateOf(false) }
    val dialogs = remember { GameDialogsState(compatOpen) }
    GameDialogs(dialogs, content, flags, side, actions)

    val notes = gameNotes(content, flags, actions, dialogs)
    // The card is only there while the page is at its top, so it never slides under the header. The bell brings both back.
    val nearTop = with(LocalDensity.current) { 24.dp.roundToPx() }
    val atTop by remember(scroll, nearTop) { derivedStateOf { scroll.value < nearTop } }
    val coroutines = rememberCoroutineScope()
    val window = windowSize()
    val notesRoom = window.notesRoom
    val tools = GameToolsState(
        noteCount = notes.size,
        bellClick = {
            if (atTop) {
                notesShown = !notesShown
            } else {
                notesShown = true
                coroutines.launch { scroll.animateScrollTo(0) }
            }
        },
        bellPlaced = { bellCenter = it },
        openMenu = { actionsOpen = true },
    )
    val toolsInHeader = GameHeaderTools(content, flags, side, actions, tools)
    val versionName = installedVersion(content.install)
    val messages = gameMessages(content, flags, side, actions, dialogs)
    val column = actionColumn(content, flags, side, actions, dialogs)
    val banner = gameBanner(content, flags, side, actions, dialogs)

    Box(Modifier.fillMaxSize().clipToBounds()) {
        DetailPage(
            title = content.game.name,
            cover = { GameCover(content) },
            scroll = scroll,
            headingInset = if (notes.isNotEmpty() && notesShown) notesRoom else 0.dp,
            aside = side.media?.takeIf { !it.isEmpty && window.width >= THUMBS_MIN_WIDTH }?.let { media -> { MediaThumbs(content.game.appId, media) } },
            artwork = content.game.heroArt,
            artworkPercent = side.artworkHeight,
            top = {
                if (!toolsInHeader) GameToolsRow(content, flags, side, actions, tools)
                connection()
            },
            pills = { GamePills(content, flags, actions.onFamilyChosen, onCompat = { dialogs.compat = true }) },
            facts = { GameFacts(content, flags, side.report.lastRun, versionName) },
            // With no main action, the steps of the tour about the buttons point at the card of the install or of its failure.
            banner = banner?.let { card -> if (column != null) card else { { Box(Modifier.tourTarget(TourIds.GAME_ACTIONS)) { card() } } } } ?: {},
            action = column?.let { { Box(Modifier.tourTarget(TourIds.GAME_ACTIONS)) { it() } } },
            notices = { GameMessages(messages, anchorActions = column == null && banner == null) },
            sections = {
                // A game without achievements, or one Steam has not answered for yet, shows nothing here.
                side.achievements?.takeIf { it.items.isNotEmpty() }?.let { AchievementsSection(it, actions.onOpenAchievements) }
                side.media?.takeIf { !it.isEmpty }?.let { MediaSection(content.game.appId, it) }
            },
        )
        if (notes.isNotEmpty() && notesShown && atTop && !(window.compact && actionsOpen)) NotesOverlay(notes, bellCenter, belowTools = !toolsInHeader, onClose = { notesShown = false })
    }
    GameMenu(
        open = actionsOpen,
        onClose = { actionsOpen = false },
        content = content,
        flags = flags,
        actions = actions,
        dialogs = dialogs,
        onTroubleshoot = side.troubleshoot.onStart,
    )
}

/** From this width the first pictures of the game stand beside its cover. */
private val THUMBS_MIN_WIDTH = 1000.dp

/** The game's own version, as its APK says: the patches raise the version code but never touch the version name. */
@Composable
private fun installedVersion(install: InstallState): String? {
    val packages = LocalContext.current.packageManager
    return (install as? InstallState.Installed)?.packageName?.let { name ->
        runCatching { packages.getPackageInfo(name, 0).versionName }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
