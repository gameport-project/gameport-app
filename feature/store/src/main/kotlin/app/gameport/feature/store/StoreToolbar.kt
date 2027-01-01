package app.gameport.feature.store

import app.gameport.core.designsystem.component.FiltersButton
import app.gameport.core.designsystem.component.ListToolbar
import androidx.compose.foundation.layout.height
import app.gameport.core.designsystem.component.GlassDropdown
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Crop169
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CountBadge
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.shell.TourDemo
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Ink
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.controlGlass

/** As tall as the search field, so what stands beside it has its height. */
private val TOOL_HEIGHT = 44.dp

/** The search with what narrows, orders and shows the list, laid out as on the other lists. */
@Composable
internal fun StoreToolbar(state: StoreUiState.Content, actions: StoreActions, onFilters: () -> Unit, count: String, tabs: @Composable () -> Unit) {
    // A phone has no room for the columns of the views.
    val narrow = windowSize().width < Dimens.CompactWidth
    ListToolbar(
        query = state.query,
        onQueryChange = actions.onQueryChanged,
        placeholder = stringResource(R.string.store_search_hint),
        count = count,
        searchModifier = Modifier.tourTarget(TourIds.STORE_SEARCH),
        tabs = tabs,
    ) {
        Box(Modifier.tourTarget(TourIds.STORE_SORT)) { SortButton(state.sort, actions.onSortChosen) }
        Box(Modifier.tourTarget(TourIds.STORE_VIEW)) {
            ViewModeButtons(state.viewMode, state.listColumns, !narrow, actions.onViewModeChosen, actions.onListColumnsToggled)
        }
        // The tabs under the search show their own choice, which is not counted here.
        FiltersButton(
            stringResource(R.string.store_filters), state.filters.activeCount - state.filters.quick.count { it == StoreFilter.NEW || it == StoreFilter.SALE }, onFilters,
            Modifier.tourTarget(TourIds.STORE_FILTERS).tourTarget(TourIds.STORE_STATE),
        )
    }
}

/** The tour of the page acts out the ways to see the games, one at each step, and puts back the one the player had. */
@Composable
internal fun StoreTourDemos(viewMode: StoreViewMode, listColumns: Int, actions: StoreActions) {
    val shown = viewMode to listColumns
    val kept = remember { arrayOfNulls<Pair<StoreViewMode, Int>>(1) }
    val putBack = {
        kept[0]?.let { (mode, columns) ->
            actions.onViewModeChosen(mode)
            actions.onListColumnsChosen(columns)
        }
        kept[0] = null
    }
    TourDemo(TourIds.DEMO_STORE_LIST, putBack) {
        if (kept[0] == null) kept[0] = shown
        tap(TourIds.STORE_VIEW_LIST)
        actions.onViewModeChosen(StoreViewMode.BANNERS)
    }
    TourDemo(TourIds.DEMO_STORE_COLUMNS, putBack) {
        tap(TourIds.STORE_VIEW_LIST)
        actions.onListColumnsToggled()
    }
    TourDemo(TourIds.DEMO_STORE_COLUMNS_AGAIN, putBack) {
        tap(TourIds.STORE_VIEW_LIST)
        actions.onListColumnsToggled()
    }
    TourDemo(TourIds.DEMO_STORE_COVERS, putBack) {
        tap(TourIds.STORE_VIEW_COVERS)
        actions.onViewModeChosen(StoreViewMode.COVERS)
    }
}

/** The order of the list: a button that names it, opening the choices. */
@Composable
private fun SortButton(sort: StoreSort, onChosen: (StoreSort) -> Unit) {
    GlassDropdown(StoreSort.entries, sort, { sortName(it) }, onChosen, Modifier.height(TOOL_HEIGHT), icon = Icons.AutoMirrored.Filled.Sort)
}

/** The three ways to see the games: wide pictures, covers or a list. The one chosen is the one the list opens with next time. */
@Composable
private fun ViewModeButtons(mode: StoreViewMode, columns: Int, showColumns: Boolean, onChosen: (StoreViewMode) -> Unit, onColumns: () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
    // The chosen one keeps the same air around it as in the menu of the header.
    Row(Modifier.controlGlass(Shapes.Pill).padding(Dimens.PillAir), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(
            Triple(StoreViewMode.BANNERS, Icons.Filled.Crop169, R.string.store_view_banners),
            Triple(StoreViewMode.COVERS, Icons.Filled.GridView, R.string.store_view_covers),
            Triple(StoreViewMode.LIST, Icons.AutoMirrored.Filled.ViewList, R.string.store_view_list),
        ).forEach { (value, icon, label) ->
            val chosen = value == mode
            // The banners button says how many games a row holds; pressed again while they are shown, it goes to the other number.
            val anchor = when (value) {
                StoreViewMode.BANNERS -> Modifier.tourTarget(TourIds.STORE_VIEW_LIST)
                StoreViewMode.COVERS -> Modifier.tourTarget(TourIds.STORE_VIEW_COVERS)
                StoreViewMode.LIST -> Modifier
            }
            Box(anchor) {
                IconButton(
                    onClick = { if (value == StoreViewMode.BANNERS && mode == StoreViewMode.BANNERS) onColumns() else onChosen(value) },
                    modifier = Modifier.size(TOOL_HEIGHT - Dimens.PillAir * 2).focusRing(CircleShape).clip(CircleShape).background(if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent),
                ) {
                    Icon(icon, contentDescription = stringResource(label), tint = if (chosen) MaterialTheme.colorScheme.onPrimary else Ink, modifier = Modifier.size(20.dp))
                }
                if (showColumns && value == StoreViewMode.BANNERS && chosen) CountBadge(columns, Modifier.align(Alignment.TopEnd), color = Ink)
            }
        }
    }
    }
}
