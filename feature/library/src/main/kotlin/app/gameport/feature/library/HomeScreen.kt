package app.gameport.feature.library

import androidx.compose.ui.platform.LocalContext
import app.gameport.core.designsystem.layout.coverWidthFor
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.SectionLink
import app.gameport.core.designsystem.component.EmptyState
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
    // The list changes with the tab: it starts again from its top.
    ResetOnChange(state.tab.toString()) { listState.scrollToItem(0) }
    val play = rememberPlay(viewModel, nav.onGameClick)
    val context = LocalContext.current
    // A port that nothing can start (removed meanwhile) opens its page instead.
    val playPort: (String) -> Unit = { id -> viewModel.portLaunchIntent(id)?.let { runCatching { context.startActivity(it) } } ?: nav.onOpenPort(id, null) }
    val backdrop = highlightedNew?.art(ArtSlot.BANNER, ArtSlot.HEADER, ArtSlot.COVER) ?: highlighted?.heroArt

    val window = LocalConfiguration.current.screenWidthDp.dp
    val onSide = state.appearance.newOnSide && state.newAndroid.isNotEmpty() && window >= SIDE_PANEL_FROM
    val panel = if (onSide) sidePanelWidth(window) + pageSide() + SIDE_PANEL_GAP else 0.dp
    val seeAllNew = { nav.onSeeAllNew(if (state.showTabs) state.tab.vrOnly else null) }
    val openNew = { id: Int -> if (state.anyKind.any { it.appId == id }) nav.onGameClick(id) else nav.onOpenStoreGame(id) }

    GamesPageFrame(state, viewModel, nav, backdrop, tabsInHeader = true) { onMenu ->
        Row(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            // The rows are cut before the column, never against it.
            modifier = Modifier.weight(1f).fillMaxHeight().padding(end = if (onSide) SIDE_PANEL_GAP else 0.dp),
            contentPadding = PaddingValues(top = Dimens.PageTop, bottom = Dimens.PageBottom),
            verticalArrangement = Arrangement.spacedBy(SECTION_GAP),
        ) {
            // Updates, patches and the connection are told in the bell; only the reading of the account stands above the rows.
            if (state.isScanning) item(key = "scan") { ScanStatus(state.scanProgress, Modifier.padding(horizontal = pageSide())) }
            // The card that tells it in words, when the player chose it and has not folded it.
            if (alertUi.cardShown) item(key = "alert-card") { AlertCard(onOpenGame = nav.onOpenStoreGame, viewModel = alerts) }
            if (state.continueGames.isNotEmpty()) {
                item(key = "continue") { ContinueRow(state, nav, coverActions(viewModel, nav.onGameClick, play, onMenu) { highlightedId = it; highlightedNew = null }, window - panel) }
            }
            if (state.newAndroid.isNotEmpty() && !onSide) {
                item(key = "android-new") {
                    Box(Modifier.tourTarget(TourIds.HOME_NEW)) {
                        NewAndroidRail(
                            state.newAndroid, state.newPrices, coverWidthFor(state.appearance.coverSize.dp), state.appearance.newRailSize,
                            onHighlight = { highlightedNew = it }, onSeeAll = seeAllNew, onClick = openNew,
                        )
                    }
                }
            }
            if (state.favoriteGames.isNotEmpty()) {
                item(key = "favorites") {
                    CoverRow(
                        stringResource(R.string.library_row_favorites), Icons.Outlined.FavoriteBorder, state.favoriteGames, state,
                        coverActions(viewModel, nav.onGameClick, play, onMenu) { highlightedId = it; highlightedNew = null },
                    )
                }
            }
            if (state.ports.isNotEmpty()) {
                item(key = "ports") { PortsRail(state.ports, state.portInstalls, state.appearance, PortRailActions(nav.onOpenPort, playPort, viewModel::onUpdatePort, viewModel::onCancelPort), viewModel::onHidePorts) }
            }
            val nothingToShow = state.continueGames.isEmpty() && state.favoriteGames.isEmpty() && state.newAndroid.isEmpty() && state.ports.isEmpty()
            if (state.homeGames.isEmpty()) {
                item(key = "empty") { EmptyState(stringResource(emptyMessage(state)), icon = Icons.Filled.GridView, iconSize = 28.dp) }
            } else if (nothingToShow) {
                item(key = "nothing") {
                    EmptyState(stringResource(R.string.library_home_nothing), icon = Icons.Filled.GridView, iconSize = 28.dp) { LibraryButton(nav.onOpenLibrary) }
                }
            }
        }
        if (onSide) {
            NewAndroidPanel(
                state.newAndroid, state.newPrices, { highlightedNew = it }, seeAllNew, openNew,
                Modifier.width(panel).fillMaxHeight().padding(end = pageSide(), top = Dimens.PageTop, bottom = Dimens.PageBottom).tourTarget(TourIds.HOME_NEW),
            )
        }
        }
    }
}

/** The games to resume: the first one large, the others as covers. */
@Composable
private fun ContinueRow(state: LibraryUiState.Content, nav: LibraryNav, actions: CoverActions, room: Dp) {
    val display = state.appearance
    // With the two tabs, a row that follows the tab says which one it lists.
    val title = stringResource(
        when {
            !state.showTabs -> R.string.library_row_continue
            display.continueScope == ContinueScope.ALL || state.tab == LibraryTab.ALL -> R.string.library_row_continue_all
            state.tab == LibraryTab.VR -> R.string.library_row_continue_vr
            else -> R.string.library_row_continue_flat
        },
    )
    val first = state.continueGames.first()
    val resume = hiltViewModel<ResumeViewModel>()
    val info by remember(first.appId) { resume.observe(first.appId) }.collectAsStateWithLifecycle(ResumeInfo())
    // Room is left for the next cover to show beside the card, which says the row goes on.
    val maxWidth = room - pageSide() * 2 - if (isCompactWindow()) NEXT_COVER_PEEK else 0.dp
    CoverRow(
        title, Icons.Outlined.PlayArrow, state.continueGames.drop(1), state, actions,
        trailing = { SectionLink(stringResource(R.string.library_title), nav.onOpenLibrary) },
        leading = {
            LastPlayedCard(
                first, state, state.playedAt[first.appId], info, maxWidth,
                onOpen = { nav.onGameClick(first.appId) },
                onPlay = { actions.onPlay(first) },
                onMenu = { actions.onMenu(first) },
                onHighlight = { actions.onHighlight(first.appId) },
            )
        },
    )
}

@Composable
private fun LibraryButton(onClick: () -> Unit) {
    PillButton(stringResource(R.string.library_title), Icons.Filled.GridView, onClick = onClick, height = Dimens.ControlSmall)
}

/** Between two rows of the home. */
private val SECTION_GAP = 18.dp

/** Under this height of the window the covers are the smallest. */
private const val SHORT_HEIGHT = 480

/** How much of the cover after the card to resume stays in sight on a narrow window. */
private val NEXT_COVER_PEEK = 56.dp
