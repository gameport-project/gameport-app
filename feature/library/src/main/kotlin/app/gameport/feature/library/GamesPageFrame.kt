package app.gameport.feature.library

import androidx.compose.ui.focus.focusTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import app.gameport.core.designsystem.shell.HeaderActions
import app.gameport.core.designsystem.shell.HeaderDownloads
import app.gameport.core.designsystem.shell.ShellShoulderKeys
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.model.Art
import app.gameport.core.model.Game

/** Starts a game from a list: the page of the game explains first what it must (a missing permission), so it opens instead when the game cannot start straight away. */
@Composable
internal fun rememberPlay(viewModel: LibraryViewModel, onGameClick: (Int) -> Unit): (Game) -> Unit {
    val context = LocalContext.current
    return { game -> viewModel.playIntent(game)?.let(context::startActivity) ?: onGameClick(game.appId) }
}

/**
 * What the home and the library have in common: their share of the header (bell, installs, and on a wide home the tabs), the shoulder buttons, the artwork behind,
 * and the actions of a game, opened by staying pressed on its cover.
 */
@Composable
internal fun GamesPageFrame(
    state: LibraryUiState.Content,
    viewModel: LibraryViewModel,
    alerts: AlertsViewModel,
    nav: LibraryNav,
    backdrop: Art?,
    tabsInHeader: Boolean = false,
    content: @Composable BoxScope.(onMenu: (Game) -> Unit) -> Unit,
) {
    var menuGame by remember { mutableStateOf<Game?>(null) }
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    // While the page itself holds the focus, a direction of the gamepad goes into it: without this nothing on the page could be reached, and no ring was ever shown.
    val focus = LocalFocusManager.current
    var onPageItself by remember { mutableStateOf(false) }
    val play = rememberPlay(viewModel, nav.onGameClick)

    // The bell and the number of installs are in the header of the app.
    HeaderActions {
        if (tabsInHeader && state.showTabs) KindTabs(state.tab, viewModel::onTabSelected, Modifier.tourTarget(TourIds.HOME_TABS))
        AlertBell(onOpenGame = nav.onOpenStoreGame, onOpenStorage = nav.onOpenSettings, viewModel = alerts)
    }
    HeaderDownloads(state.installing)
    if (state.showTabs) ShellShoulderKeys(onPrevious = { viewModel.onTabSelected(LibraryTab.VR) }, onNext = { viewModel.onTabSelected(LibraryTab.FLAT) })

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .onFocusChanged { onPageItself = it.isFocused }
            .onKeyEvent { event -> onPageItself && event.type == KeyEventType.KeyDown && event.key in DIRECTIONS && focus.moveFocus(FocusDirection.Enter) }
            .focusTarget(),
    ) {
        if (state.appearance.backdrop) Backdrop(backdrop, state.appearance.backdropStrength)
        content { menuGame = it }
        menuGame?.let { game ->
            GameMenu(
                game = game,
                installed = game.appId in state.installedIds,
                hasUpdate = game.appId in state.updatable,
                needsAttention = game.appId in state.attention,
                favorite = game.appId in state.favoriteIds,
                actions = GameMenuActions(
                    onOpen = nav.onGameClick,
                    onPlay = play,
                    onSettings = nav.onOpenGameSettings,
                    onToggleFavorite = viewModel::onToggleFavorite,
                    onUpdate = viewModel::onUpdate,
                    onRepatch = viewModel::onRepatch,
                    onHide = viewModel::onHide,
                ),
                onDismiss = { menuGame = null },
            )
        }
    }
}

private val DIRECTIONS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
