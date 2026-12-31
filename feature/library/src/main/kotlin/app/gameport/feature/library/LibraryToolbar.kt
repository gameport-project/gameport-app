package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CountBadge
import app.gameport.core.designsystem.component.GlassDropdown
import app.gameport.core.designsystem.component.GlassSearchField
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.model.LibrarySort

/** The search, the tabs, the order and the filters on one line when the window has room, the search alone on its line otherwise; with how many games are listed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryToolbar(
    state: LibraryUiState.Content,
    onQueryChanged: (String) -> Unit,
    onTabSelected: (LibraryTab) -> Unit,
    onSortSelected: (LibrarySort) -> Unit,
    onFiltersChanged: (LibraryFilters) -> Unit,
    onOpenFilters: () -> Unit,
) {
    val wide = LocalConfiguration.current.screenWidthDp >= ONE_LINE_WIDTH
    val compact = isCompactWindow()
    val search: @Composable (Modifier) -> Unit = { modifier ->
        GlassSearchField(state.query, onQueryChanged, stringResource(R.string.library_search_hint), modifier.tourTarget(TourIds.HOME_SEARCH))
    }
    val tools: @Composable () -> Unit = {
        if (state.showTabs) KindTabs(state.tab, onTabSelected, height = TOOL_HEIGHT)
        GlassDropdown(LibrarySort.entries, state.appearance.sort, { stringResource(sortLabel(it)) }, onSortSelected, Modifier.height(TOOL_HEIGHT), icon = Icons.AutoMirrored.Filled.Sort)
        GlassDropdown(
            InstallFilter.entries, state.filters.install, { stringResource(installLabel(it)) },
            onSelect = { onFiltersChanged(state.filters.copy(install = it)) }, modifier = Modifier.height(TOOL_HEIGHT), icon = Icons.Filled.DownloadDone,
        )
        // The number of filters narrowing the list sits on the button, so a filter left on is never a mystery. A phone has room for its icon alone.
        Box(Modifier.tourTarget(TourIds.HOME_FILTERS)) {
            if (compact) CircleButton(Icons.Filled.FilterList, stringResource(R.string.library_filters), onOpenFilters, size = TOOL_HEIGHT)
            else PillButton(stringResource(R.string.library_filters), Icons.Filled.FilterList, onClick = onOpenFilters, height = TOOL_HEIGHT)
            CountBadge(state.filters.activeCount, Modifier.align(Alignment.TopEnd))
        }
    }
    val count: @Composable (Modifier) -> Unit = { modifier ->
        Text(pluralStringResource(R.plurals.library_count, state.allGames.size, state.allGames.size), modifier, style = MaterialTheme.typography.bodySmall)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                search(Modifier.weight(1f))
                tools()
            }
            count(Modifier)
        } else {
            search(Modifier.fillMaxWidth())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                tools()
                count(Modifier.padding(start = 4.dp))
            }
        }
        if (state.isScanning) ScanStatus(state.scanProgress)
    }
}

private fun sortLabel(sort: LibrarySort): Int = when (sort) {
    LibrarySort.RECENTLY_ADDED -> R.string.library_sort_added
    LibrarySort.NAME -> R.string.library_sort_name
    LibrarySort.RECENTLY_PLAYED -> R.string.library_sort_played
    LibrarySort.RECENTLY_INSTALLED -> R.string.library_sort_installed
}

internal fun installLabel(install: InstallFilter): Int = when (install) {
    InstallFilter.ALL -> R.string.filter_all
    InstallFilter.INSTALLED -> R.string.filter_installed
    InstallFilter.NOT_INSTALLED -> R.string.filter_not_installed
}

/** The height of the search field, which the tools beside it share. */
private val TOOL_HEIGHT = 44.dp

/** From this width the search and all its tools share a line without the search being squeezed. */
private const val ONE_LINE_WIDTH = 900
