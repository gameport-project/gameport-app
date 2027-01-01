package app.gameport.feature.compat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.GlassSearchField
import app.gameport.core.designsystem.component.SectionTab
import app.gameport.core.designsystem.component.SectionTabs
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.pageSide

/**
 * What the players say of each game, device by device: the numbers behind the marks on the covers of the home. A game of the account opens its own
 * page, a game the account does not have opens the page of the store.
 */
@Composable
fun CompatScreen(onBack: () -> Unit, onGameClick: (Int) -> Unit, onUnownedClick: (Int) -> Unit, viewModel: CompatViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CompatContent(state, onBack, viewModel::onQueryChanged, viewModel::onFilterChosen) { entry ->
        if (entry.inLibrary) onGameClick(entry.counts.appId) else onUnownedClick(entry.counts.appId)
    }
}

@Composable
private fun CompatContent(state: CompatUiState, onBack: () -> Unit, onQueryChanged: (String) -> Unit, onFilterChosen: (CompatFilter) -> Unit, onEntry: (CompatEntry) -> Unit) {
    Scaffold { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = pageSide(maxWidth)
            // Two columns where the screen is wide, one where it is not.
            val columns = ((maxWidth - side * 2 + CARD_GAP) / (CARD_MIN_WIDTH + CARD_GAP)).toInt().coerceIn(1, 2)
            // The title, the search and the filters scroll away with the cards, which then have the whole height. The bottom margin matches the top one.
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = side, end = side, bottom = Dimens.PageBottom),
                verticalArrangement = Arrangement.spacedBy(CARD_GAP),
            ) {
                item("header") { CompatHeader(onBack, stringResource(R.string.compat_subtitle)) }
                when (state) {
                    CompatUiState.Loading -> item("loading") { Box(Modifier.fillParentMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    CompatUiState.Unavailable -> item("unavailable") { EmptyState(stringResource(R.string.compat_unavailable)) }
                    is CompatUiState.Content -> compatList(state, columns, onQueryChanged, onFilterChosen, onEntry)
                }
            }
        }
    }
}

private fun LazyListScope.compatList(state: CompatUiState.Content, columns: Int, onQueryChanged: (String) -> Unit, onFilterChosen: (CompatFilter) -> Unit, onEntry: (CompatEntry) -> Unit) {
    item("search") {
        GlassSearchField(
            value = state.query,
            onValueChange = onQueryChanged,
            placeholder = stringResource(R.string.compat_search_hint),
            modifier = Modifier.fillMaxWidth().tourTarget(TourIds.TABLE_SEARCH),
        )
    }
    item("filters") {
        val filters = listOf(CompatFilter.ALL, CompatFilter.WORKS, CompatFilter.FAILS)
        SectionTabs(
            listOf(
                SectionTab(stringResource(R.string.compat_filter_all), Icons.Filled.GridView),
                SectionTab(stringResource(R.string.compat_filter_works), Icons.Filled.Check),
                SectionTab(stringResource(R.string.compat_filter_fails), Icons.Filled.Close),
            ),
            filters.indexOf(state.filter),
            { onFilterChosen(filters[it]) },
            Modifier.tourTarget(TourIds.TABLE_FILTERS),
        )
    }
    if (state.entries.isEmpty()) {
        item("empty") { EmptyState(stringResource(if (state.query.isBlank()) R.string.compat_empty else R.string.compat_no_match)) }
    } else {
        // Cards are laid in rows of one height, so that a card unfolded stretches its neighbour.
        items(state.entries.chunked(columns), key = { row -> row.first().counts.appId }) { row ->
            val firstRow = row.first().counts.appId == state.entries.first().counts.appId
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                row.forEach { entry ->
                    CompatCard(entry, state.deviceKind, Modifier.weight(1f).fillMaxHeight(), first = firstRow && entry === row.first()) { onEntry(entry) }
                }
                // The last row keeps the width of its cards.
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

private val CARD_MIN_WIDTH = 360.dp
private val CARD_GAP = 12.dp
