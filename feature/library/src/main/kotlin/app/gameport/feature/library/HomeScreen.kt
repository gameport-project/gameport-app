package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.SectionLink
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.PatchAllDialog
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.ResetOnChange
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.ArtSlot
import app.gameport.core.model.ContinueScope
import app.gameport.core.model.CoverSize
import app.gameport.core.model.Game

/** The start page. */
@Composable
internal fun HomePage(nav: LibraryNav, viewModel: LibraryViewModel, alerts: AlertsViewModel) {
    when (val state = viewModel.uiState.collectAsStateWithLifecycle().value) {
        LibraryUiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        is LibraryUiState.Content -> Surface(Modifier.fillMaxSize(), color = Color.Transparent) { HomeScreen(state, nav, viewModel, alerts) }
    }
}

/** The game to resume, the new Android versions, the favourites and the installed ports, each as the home settings say. The artwork of the highlighted one fills the screen behind. */
@Composable
private fun HomeScreen(shown: LibraryUiState.Content, nav: LibraryNav, viewModel: LibraryViewModel, alerts: AlertsViewModel) {
    // The window of "patch all": opened by the notice that starts it, and by the same notice while it runs. Closing it stops nothing.
    var patchWindow by rememberSaveable { mutableStateOf(false) }
    val height = LocalConfiguration.current.screenHeightDp
    // A short window takes the smallest covers, and so a smaller card to resume beside them: the card and its button are in view under the notices.
    val state = if (height >= SHORT_HEIGHT) shown else shown.copy(appearance = shown.appearance.copy(coverSize = CoverSize.MINI))
    var highlightedId by remember(state.tab) { mutableStateOf<Int?>(null) }
    // The game of the new-versions carousel being pointed at: its picture fills the page behind, as a cover's does.
    var highlightedNew by remember(state.tab) { mutableStateOf<AndroidApp?>(null) }
    val highlighted = (state.continueGames + state.favoriteGames).firstOrNull { it.appId == highlightedId }
        ?: state.homeLastPlayed
        ?: state.homeGames.firstOrNull()
    val listState = rememberLazyListState()
    val alertUi by alerts.ui.collectAsStateWithLifecycle()
    val tabsAbove = state.showTabs && LocalConfiguration.current.screenWidthDp < TABS_IN_HEADER_WIDTH
    // The list changes with the tab: it starts again from its top.
    ResetOnChange(state.tab.toString()) { listState.scrollToItem(0) }
    val play = rememberPlay(viewModel, nav.onGameClick)
    // Wide enough, the tabs stand in the header; otherwise above the rows.
    val tabsInHeader = LocalConfiguration.current.screenWidthDp >= TABS_IN_HEADER_WIDTH
    val backdrop = highlightedNew?.art(ArtSlot.BANNER, ArtSlot.HEADER, ArtSlot.COVER) ?: highlighted?.heroArt

    GamesPageFrame(state, viewModel, nav, backdrop, tabsInHeader) { onMenu ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = Dimens.PageTop, bottom = Dimens.PageBottom),
            verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
        ) {
            // Only what has something to say takes a place, so the margin at the top stays the one of the bottom.
            if (tabsAbove || state.isScanning || state.hasNotices) {
                item(key = "notices") {
                    HomeNotices(state, nav, showTabs = tabsAbove, onTabSelected = viewModel::onTabSelected) {
                        if (!state.patchAll.running) viewModel.onPatchAll()
                        patchWindow = true
                    }
                }
            }
            // The card that tells it in words, when the player chose it and has not folded it.
            if (alertUi.cardShown) item(key = "alert-card") { AlertCard(onOpenGame = nav.onOpenStoreGame, viewModel = alerts) }
            if (state.continueGames.isNotEmpty()) {
                item(key = "continue") { ContinueRow(state, nav, play, onMenu) { highlightedId = it; highlightedNew = null } }
            }
            if (state.newAndroid.isNotEmpty()) {
                item(key = "android-new") {
                    Box(Modifier.tourTarget(TourIds.HOME_NEW)) {
                        NewAndroidRail(state.newAndroid, state.newPrices, state.appearance.coverSize.dp.dp, state.appearance.newRailSize, onHighlight = { highlightedNew = it }) { id ->
                            if (state.anyKind.any { it.appId == id }) nav.onGameClick(id) else nav.onOpenStoreGame(id)
                        }
                    }
                }
            }
            if (state.favoriteGames.isNotEmpty()) {
                item(key = "favorites") {
                    CoverRow(
                        stringResource(R.string.library_row_favorites), Icons.Filled.FavoriteBorder, state.favoriteGames, state,
                        nav.onGameClick, play, onMenu, onHighlight = { highlightedId = it; highlightedNew = null },
                    )
                }
            }
            if (state.ports.isNotEmpty()) {
                item(key = "ports") { PortsRail(state.ports, state.appearance, nav.onOpenPort, viewModel::onHidePorts) }
            }
            val nothingToShow = state.continueGames.isEmpty() && state.favoriteGames.isEmpty() && state.newAndroid.isEmpty() && state.ports.isEmpty()
            if (state.homeGames.isEmpty()) {
                item(key = "empty") { EmptyState(stringResource(emptyMessage(state)), icon = Icons.Filled.GridView) }
            } else if (nothingToShow) {
                item(key = "nothing") {
                    EmptyState(stringResource(R.string.library_home_nothing), icon = Icons.Filled.GridView) { LibraryButton(nav.onOpenLibrary) }
                }
            }
        }
        if (patchWindow) {
            state.patchAll.progress?.let { progress ->
                PatchAllDialog(
                    state = progress,
                    names = state.anyKind.associate { it.appId to it.name },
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

/** The games to resume: the first one large, the others as covers. */
@Composable
private fun ContinueRow(state: LibraryUiState.Content, nav: LibraryNav, onPlay: (Game) -> Unit, onMenu: (Game) -> Unit, onHighlight: (Int) -> Unit) {
    val display = state.appearance
    // On a headset the row says whose games it lists: both tabs', or the tab shown.
    val title = stringResource(
        when {
            !state.showTabs -> R.string.library_row_continue
            display.continueScope == ContinueScope.ALL -> R.string.library_row_continue_all
            state.tab == LibraryTab.VR -> R.string.library_row_continue_vr
            else -> R.string.library_row_continue_flat
        },
    )
    val first = state.continueGames.first()
    val maxWidth = LocalConfiguration.current.screenWidthDp.dp - pageSide() * 2
    CoverRow(
        title, Icons.Outlined.PlayArrow, state.continueGames.drop(1), state, nav.onGameClick, onPlay, onMenu, onHighlight,
        trailing = { SectionLink(stringResource(R.string.library_title), nav.onOpenLibrary) },
        leading = {
            LastPlayedCard(
                first, state, state.playedAt[first.appId], maxWidth,
                onOpen = { nav.onGameClick(first.appId) },
                onPlay = { onPlay(first) },
                onMenu = { onMenu(first) },
                onHighlight = { onHighlight(first.appId) },
            )
        },
    )
}

@Composable
private fun LibraryButton(onClick: () -> Unit) {
    PillButton(stringResource(R.string.library_title), Icons.Filled.GridView, onClick = onClick, height = Dimens.ControlSmall)
}

private const val TABS_IN_HEADER_WIDTH = 720

/** Under this height of the window the covers are the smallest. */
private const val SHORT_HEIGHT = 480
