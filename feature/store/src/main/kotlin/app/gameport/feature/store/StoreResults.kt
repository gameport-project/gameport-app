package app.gameport.feature.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AlertNote
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.AndroidApp

/** A card of the list narrower than this has its picture over its text. */
private val ROW_CARD_MIN_WIDTH = 460.dp

/** The narrowest a card of the list may be: the player's number of cards a row is lowered to what the window holds. */
private val CARD_MIN_WIDTH = 160.dp

/** A stacked card narrower than this says less: no price before the sale, no count of reviews. */
private val NARROW_CARD_WIDTH = 230.dp

/** The games, or what says why there is none, with [header] scrolling above them when it is given. */
@Composable
internal fun StoreResults(
    state: StoreUiState.Content,
    actions: StoreActions,
    gridState: LazyGridState,
    onPointed: (AndroidApp, Boolean) -> Unit,
    header: (@Composable () -> Unit)?,
) {
    val compatOn = state.filters.quick.any { it in COMPAT_FILTERS && it != StoreFilter.UNREPORTED }
    // Whatever narrows or orders the list, quick filter, panel, sort or search, sends it back to its top. The first composition, and the return from a
    // game page, keep the place the list was at.
    val shape = state.filters.encode() + "|" + state.sort.name + "|" + state.query
    var seenShape by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(shape) {
        if (seenShape != null && seenShape != shape) gridState.scrollToItem(0)
        seenShape = shape
    }
    val covers = state.viewMode == StoreViewMode.COVERS
    val gap = if (covers) Dimens.BlockGap else 10.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = state.listColumns.coerceAtMost(((maxWidth + gap) / (CARD_MIN_WIDTH + gap)).toInt()).coerceAtLeast(1)
        val cardWidth = (maxWidth - gap * (columns - 1)) / columns
        val stacked = columns >= 3 || cardWidth < ROW_CARD_MIN_WIDTH
        LazyVerticalGrid(
            modifier = Modifier.fillMaxSize().tourTarget(TourIds.STORE_LIST),
            state = gridState,
            columns = if (covers) GridCells.Adaptive(minSize = state.coverWidth.dp) else GridCells.Fixed(columns),
            contentPadding = PaddingValues(bottom = Dimens.PageBottom),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            header?.let { fullRow("header") { it() } }
            if (state.apps.isEmpty()) {
                fullRow("empty") {
                    if (compatOn) {
                        CompatEmpty(state.withoutReports, wanted = StoreFilter.COMPATIBLE in state.filters.quick, onRemove = actions.onCompatFilterRemoved)
                    } else {
                        EmptyState(stringResource(R.string.store_empty))
                    }
                }
                return@LazyVerticalGrid
            }
            // The compatibility filter lists only the games the players reported on: the others are not hidden for being incompatible, and the list says so.
            if (compatOn && state.withoutReports > 0) {
                fullRow("unreported") { AlertNote(null, pluralStringResource(R.plurals.store_compat_hidden, state.withoutReports, state.withoutReports)) }
            }
            // The games on sale come first, over the whole width, and only while nothing is searched.
            if (state.promos.isNotEmpty() && state.query.isBlank()) {
                fullRow("promos") { PromoRail(state.promos, state.prices, state.levels, state.deviceKind, onPointed, actions.onStoreGame) }
                // The list has its own title under the sales, so the two read as two things.
                fullRow("all-games") { SectionHeader(stringResource(R.string.store_all_games), Modifier.padding(top = 8.dp)) }
            }
            items(state.apps, key = { it.appid }) { app ->
                val card = StoreCard(
                    app = app,
                    owned = app.appid in state.ownedIds,
                    isNew = app.appid in state.newIds,
                    level = state.levels[app.appid],
                    price = state.prices[app.appid],
                    sortValue = sortValueOf(app, state.sort),
                    deviceKind = state.deviceKind,
                )
                val open = { if (app.appid in state.libraryIds) actions.onGameClick(app.appid) else actions.onStoreGame(app.appid) }
                Pointable({ on -> onPointed(app, on) }) { pointed ->
                    when {
                        covers -> GameCover(card, open)
                        stacked -> StackedGameCard(card, narrow = cardWidth < NARROW_CARD_WIDTH, pointed, open)
                        else -> GameRow(card, pointed, open)
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.fullRow(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/**
 * What an empty list says when a compatibility filter is on. The filter keeps only the games that players reported on for this device, so an empty list does not mean that
 * nothing is compatible: when games were left out for want of a report, the text says so, with how many, and the filter can be removed from there.
 */
@Composable
private fun CompatEmpty(withoutReports: Int, wanted: Boolean, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (withoutReports > 0) {
            AlertNote(
                stringResource(R.string.store_compat_empty_title),
                stringResource(R.string.store_compat_empty_text) + "\n" + pluralStringResource(R.plurals.store_compat_hidden, withoutReports, withoutReports),
            )
        } else {
            AlertNote(null, stringResource(if (wanted) R.string.store_compat_none_works else R.string.store_compat_none_fails))
        }
        PillButton(stringResource(R.string.store_compat_remove), Icons.Filled.Close, onRemove)
    }
}
