package app.gameport.feature.compat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.CAPITAL_HEIGHT
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.GlassSearchField
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.OkGreen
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
            Column(Modifier.fillMaxSize().padding(start = side, end = side, top = Dimens.PageTop), verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                CompatHeader(onBack, stringResource(R.string.compat_subtitle))
                when (state) {
                    CompatUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    CompatUiState.Unavailable -> EmptyState(stringResource(R.string.compat_unavailable))
                    is CompatUiState.Content -> CompatList(state, onQueryChanged, onFilterChosen, onEntry)
                }
            }
        }
    }
}

@Composable
private fun CompatList(state: CompatUiState.Content, onQueryChanged: (String) -> Unit, onFilterChosen: (CompatFilter) -> Unit, onEntry: (CompatEntry) -> Unit) {
    GlassSearchField(
        value = state.query,
        onValueChange = onQueryChanged,
        placeholder = stringResource(R.string.compat_search_hint),
        modifier = Modifier.fillMaxWidth().tourTarget(TourIds.TABLE_SEARCH),
    )
    Row(Modifier.horizontalScroll(rememberScrollState()).tourTarget(TourIds.TABLE_FILTERS), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterPill(stringResource(R.string.compat_filter_all), state.filter == CompatFilter.ALL, { onFilterChosen(CompatFilter.ALL) }, solid = true, leading = {
            Icon(Icons.Filled.GridView, contentDescription = null, tint = if (state.filter == CompatFilter.ALL) MaterialTheme.colorScheme.onPrimary else Color.White, modifier = Modifier.size(16.dp))
        })
        VerdictFilter(CompatFilter.WORKS, state.filter, R.string.compat_filter_works, Glyph.CHECK, OkGreen, onFilterChosen)
        VerdictFilter(CompatFilter.FAILS, state.filter, R.string.compat_filter_fails, Glyph.CROSS, HideRed, onFilterChosen)
    }
    if (state.entries.isEmpty()) {
        EmptyState(stringResource(if (state.query.isBlank()) R.string.compat_empty else R.string.compat_no_match))
    } else {
        // Two columns where the screen is wide, one where it is not. Cards are laid in rows of one height, so that a card unfolded
        // stretches its neighbour; the bottom margin matches the top one.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = ((maxWidth + CARD_GAP) / (CARD_MIN_WIDTH + CARD_GAP)).toInt().coerceIn(1, 2)
            LazyColumn(contentPadding = PaddingValues(bottom = Dimens.PageBottom), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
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
    }
}

/** A quick filter: its mark is always in its colour, and the whole pill takes the colour while the filter is on; touching it again takes it off. */
@Composable
private fun VerdictFilter(filter: CompatFilter, chosen: CompatFilter, label: Int, glyph: Glyph, colour: Color, onChosen: (CompatFilter) -> Unit) {
    val capitals = with(LocalDensity.current) { (MaterialTheme.typography.labelLarge.fontSize * CAPITAL_HEIGHT).toDp() }
    FilterPill(stringResource(label), chosen == filter, { onChosen(filter) }, accent = colour, leading = { CompatGlyph(glyph, colour, capitals) })
}

private val CARD_MIN_WIDTH = 360.dp
private val CARD_GAP = 12.dp
