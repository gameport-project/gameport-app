package app.gameport.feature.library

import app.gameport.core.designsystem.shell.HeaderHelp
import app.gameport.core.model.TourKind
import app.gameport.core.designsystem.shell.HeaderLead
import app.gameport.core.designsystem.shell.ShellArtwork
import app.gameport.core.designsystem.theme.Dimens
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.gameport.core.designsystem.layout.GamepadPage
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
 * What the home and the library have in common: their share of the header (installs, and on a wide home the tabs), the shoulder buttons, the artwork behind,
 * and the actions of a game, opened by staying pressed on its cover.
 */
@Composable
internal fun GamesPageFrame(
    state: LibraryUiState.Content,
    viewModel: LibraryViewModel,
    nav: LibraryNav,
    backdrop: Art?,
    tabsInHeader: Boolean = false,
    content: @Composable BoxScope.(onMenu: (Game) -> Unit) -> Unit,
) {
    var menuGame by remember { mutableStateOf<Game?>(null) }
    val play = rememberPlay(viewModel, nav.onGameClick)

    // The number of installs and, on a wide home, the tabs are in the header of the app.
    if (tabsInHeader && state.showTabs) HeaderLead { KindTabs(state.tab, viewModel::onTabSelected, Modifier.tourTarget(TourIds.HOME_TABS), height = Dimens.HeaderButton) }
    ShellArtwork(backdrop)
    HeaderHelp(TourKind.HOME)
    HeaderDownloads(state.installing)
    if (state.showTabs) ShellShoulderKeys(
        onPrevious = { viewModel.onTabSelected(LibraryTab.entries[(state.tab.ordinal - 1).coerceAtLeast(0)]) },
        onNext = { viewModel.onTabSelected(LibraryTab.entries[(state.tab.ordinal + 1).coerceAtMost(LibraryTab.entries.lastIndex)]) },
    )

    GamepadPage {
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
