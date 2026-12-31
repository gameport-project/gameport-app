package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.layout.ResetOnChange
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens

/** The full collection. */
@Composable
internal fun LibraryPage(nav: LibraryNav, viewModel: LibraryViewModel, alerts: AlertsViewModel) {
    when (val state = viewModel.uiState.collectAsStateWithLifecycle().value) {
        LibraryUiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        is LibraryUiState.Content -> Surface(Modifier.fillMaxSize(), color = Color.Transparent) { LibraryScreen(state, nav, viewModel, alerts) }
    }
}

/** Every game in a grid under its search; the toolbar scrolls with it, which leaves the whole height to the covers on a short window. */
@Composable
private fun LibraryScreen(state: LibraryUiState.Content, nav: LibraryNav, viewModel: LibraryViewModel, alerts: AlertsViewModel) {
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    var highlightedId by remember(state.tab, state.query) { mutableStateOf<Int?>(null) }
    val highlighted = state.allGames.firstOrNull { it.appId == highlightedId } ?: state.lastPlayed ?: state.allGames.firstOrNull()
    val gridState = rememberLazyGridState()
    // The list changes with the tab and the search: it starts again from its top.
    ResetOnChange("${state.tab}|${state.query}") { gridState.scrollToItem(0) }
    val play = rememberPlay(viewModel, nav.onGameClick)
    val display = state.appearance
    val pill = rememberCoverPill()
    val side = pageSide()
    // With the pill, each cell already keeps empty room above its cover: a highlighted cover and its ring grow into it.
    val gap = if (display.heroBanner) PILL_ROW_GAP else maxOf(display.coverSpacing.dp.dp, overshootOf(display.coverSize.dp))

    GamesPageFrame(state, viewModel, nav, highlighted?.heroArt) { onMenu ->
        Box(Modifier.fillMaxSize().clipToBounds().tourTarget(TourIds.HOME_ALL).onGloballyPositioned { pill.origin = it.positionInRoot() }) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(display.coverSize.dp.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = side, end = side, top = Dimens.PageTop, bottom = Dimens.PageBottom),
                horizontalArrangement = Arrangement.spacedBy(display.coverSpacing.dp.dp),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                item(key = "toolbar", span = { GridItemSpan(maxLineSpan) }) {
                    LibraryToolbar(state, viewModel::onQueryChanged, viewModel::onTabSelected, viewModel::onSortSelected) { filtersOpen = true }
                }
                if (state.allGames.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { 
                        // A search or filters that leave nothing are told apart from a library with nothing in it.
                        val noMatch = !state.isScanning && !state.libraryIsEmpty
                        EmptyState(stringResource(emptyMessage(state)), Modifier.padding(top = 24.dp), icon = if (noMatch) Icons.Filled.Search else Icons.Filled.GridView, iconSize = 28.dp)
                    }
                }
                items(state.allGames, key = { it.appId }) { game ->
                    CoverCell(game, state, pill, nav.onGameClick, onMenu, onHighlight = { highlightedId = it })
                }
            }
            CoverPillOverlay(pill, state.allGames, state, play, nav.onGameClick)
        }
        FilterPanel(open = filtersOpen, count = state.allGames.size, filters = state.filters, onChange = viewModel::onFiltersChanged, onClose = { filtersOpen = false })
    }
}

private val PILL_ROW_GAP = 2.dp
