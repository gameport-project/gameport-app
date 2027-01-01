package app.gameport.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.CoverGrid
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.fullRow
import app.gameport.core.designsystem.component.rememberCoverPill
import app.gameport.core.designsystem.layout.ResetOnChange
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget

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

    GamesPageFrame(state, viewModel, nav, highlighted?.heroArt) { onMenu ->
        CoverGrid(display, pill, gridState, Modifier.tourTarget(TourIds.HOME_ALL), overlay = { CoverPillOverlay(pill, state.allGames, state, play, nav.onGameClick) }) {
            fullRow("toolbar") { LibraryToolbar(state, viewModel::onQueryChanged, viewModel::onTabSelected, viewModel::onSortSelected) { filtersOpen = true } }
            if (state.allGames.isEmpty()) {
                fullRow("empty") {
                    // A search or filters that leave nothing are told apart from a library with nothing in it.
                    val noMatch = !state.isScanning && !state.libraryIsEmpty
                    EmptyState(stringResource(emptyMessage(state)), Modifier.padding(top = 24.dp), icon = if (noMatch) Icons.Filled.Search else Icons.Filled.GridView, iconSize = 28.dp)
                }
            }
            items(state.allGames, key = { it.appId }) { game ->
                CoverCell(game, state, pill, nav.onGameClick, onMenu, onHighlight = { highlightedId = it })
            }
        }
        FilterPanel(open = filtersOpen, count = state.allGames.size, filters = state.filters, onChange = viewModel::onFiltersChanged, onClose = { filtersOpen = false })
    }
}
