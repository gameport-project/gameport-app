package app.gameport.feature.store

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Crop169
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropMenu
import app.gameport.core.designsystem.component.BackdropMenuItem
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CountBadge
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SearchToolbar
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.layout.dialogMaxHeight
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

/** The search with what narrows, orders and shows the list: on one line, or under the search, on as many lines as they need (one that scrolls sideways on a [short] window). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreToolbar(
    state: StoreUiState.Content,
    actions: StoreActions,
    wrapped: Boolean,
    short: Boolean,
    onFilters: () -> Unit,
    /** A small window: the filters are one icon beside the search, then the order, the view and [count] on one line. */
    small: Boolean = false,
    count: @Composable (Modifier) -> Unit = {},
) {
    // A phone has no room for the words beside the search: the filters keep theirs on the line under it.
    val narrow = windowSize().width < Dimens.CompactWidth
    val filters: @Composable () -> Unit = {
        // The number of things narrowing the list sits on the button, as on the home, so a filter left on is never a mystery. In a small window the switches are behind it too.
        Box(Modifier.tourTarget(TourIds.STORE_FILTERS).tourTarget(TourIds.STORE_STATE)) {
            if (small && !narrow) CircleButton(Icons.Filled.FilterList, stringResource(R.string.store_filters), onFilters, size = TOOL_HEIGHT)
            else PillButton(stringResource(R.string.store_filters), Icons.Filled.FilterList, onFilters, height = TOOL_HEIGHT)
            // The tabs above the list show their own choice.
            CountBadge(state.filters.activeCount - state.filters.quick.count { it == StoreFilter.NEW || it == StoreFilter.SALE }, Modifier.align(Alignment.TopEnd))
        }
    }
    val arrange: @Composable () -> Unit = {
        Box(Modifier.tourTarget(TourIds.STORE_SORT)) { SortButton(state.sort, actions.onSortChosen) }
        Box(Modifier.tourTarget(TourIds.STORE_VIEW)) {
            ViewModeButtons(state.viewMode, state.listColumns, !narrow, actions.onViewModeChosen, actions.onListColumnsToggled)
        }
    }
    val tools: @Composable () -> Unit = {
        filters()
        arrange()
    }
    val search: @Composable (@Composable RowScope.() -> Unit) -> Unit = { beside ->
        SearchToolbar(state.query, actions.onQueryChanged, stringResource(R.string.store_search_hint), searchModifier = Modifier.tourTarget(TourIds.STORE_SEARCH), tools = beside)
    }
    Column(Modifier.padding(bottom = if (short) 8.dp else STORE_GAP), verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 10.dp)) {
        if (small || narrow) {
            search { if (!narrow) filters() }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (narrow) filters()
                arrange()
                // The other layouts have the count under the toolbar.
                if (small) count(Modifier)
            }
        } else if (wrapped) {
            search {}
            if (short) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { tools() }
            } else {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { tools() }
            }
        } else {
            search { tools() }
        }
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
    var open by remember { mutableStateOf(false) }
    Box {
        PillButton(sortName(sort), Icons.AutoMirrored.Filled.Sort, { open = true }, height = TOOL_HEIGHT)
        BackdropMenu(expanded = open, onDismissRequest = { open = false }) {
            StoreSort.entries.forEach { value ->
                BackdropMenuItem(sortName(value), onClick = { open = false; onChosen(value) }, selected = value == sort)
            }
        }
    }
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
