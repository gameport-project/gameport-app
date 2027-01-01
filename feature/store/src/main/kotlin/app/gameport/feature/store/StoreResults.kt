package app.gameport.feature.store

import app.gameport.core.designsystem.layout.coverWidthFor
import app.gameport.core.designsystem.component.RING_ROOM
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AlertNote
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.ResetOnChange
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.AndroidApp

/** The narrowest a wide picture may be: the player's number a row is lowered to what the window holds. */
private val BANNER_MIN_WIDTH = 200.dp

/** The narrowest a line of the list may be. */
private val ROW_MIN_WIDTH = 460.dp

private val BANNER_GAP = 14.dp

/** The games, or what says why there is none. */
@Composable
internal fun StoreResults(
    state: StoreUiState.Content,
    actions: StoreActions,
    gridState: LazyGridState,
    onPointed: (AndroidApp, Boolean) -> Unit,
    extras: StoreCardExtras = StoreCardExtras(),
) {
    val compatOn = state.filters.quick.any { it in COMPAT_FILTERS && it != StoreFilter.UNREPORTED }
    // Whatever narrows or orders the list, quick filter, panel, sort or search, sends it back to its top.
    val shape = state.filters.encode() + "|" + state.sort.name + "|" + state.query
    ResetOnChange(shape) { gridState.scrollToItem(0) }
    val mode = state.viewMode
    val gap = if (mode == StoreViewMode.LIST) 10.dp else BANNER_GAP
    val tagNames = remember(state.tagOptions) { state.tagOptions.associate { it.id to it.name } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = maxWidth - RING_ROOM * 2
        val banners = state.listColumns.coerceAtMost(((room + gap) / (BANNER_MIN_WIDTH + gap)).toInt()).coerceAtLeast(1)
        LazyVerticalGrid(
            modifier = Modifier.fillMaxSize().tourTarget(TourIds.STORE_LIST),
            state = gridState,
            columns = when (mode) {
                StoreViewMode.BANNERS -> GridCells.Fixed(banners)
                StoreViewMode.COVERS -> GridCells.Adaptive(minSize = coverWidthFor(state.coverWidth))
                StoreViewMode.LIST -> GridCells.Adaptive(minSize = minOf(ROW_MIN_WIDTH, room))
            },
            contentPadding = PaddingValues(start = RING_ROOM, end = RING_ROOM, top = RING_ROOM, bottom = Dimens.PageBottom),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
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
            items(state.apps, key = { it.appid }) { app ->
                val card = StoreCard(
                    app = app,
                    owned = app.appid in state.ownedIds,
                    isNew = app.appid in state.newIds,
                    level = state.levels[app.appid],
                    price = state.prices[app.appid],
                    sortValue = sortValueOf(app, state.sort),
                    deviceKind = state.deviceKind,
                    genres = app.tags.mapNotNull { tagNames[it] }.take(2),
                    wished = app.appid in extras.wished,
                    lowest = extras.lowest[app.appid],
                    onToggleWish = { actions.onToggleWish(app.appid) },
                )
                val open = { if (app.appid in state.libraryIds) actions.onGameClick(app.appid) else actions.onStoreGame(app.appid) }
                val point = { on: Boolean ->
                    if (on) actions.onHighlight(app.appid)
                    onPointed(app, on)
                }
                Pointable(point) { pointed ->
                    when (mode) {
                        StoreViewMode.BANNERS -> BannerCard(card, open)
                        StoreViewMode.COVERS -> GameCover(card, open)
                        StoreViewMode.LIST -> GameRow(card, pointed, open)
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
