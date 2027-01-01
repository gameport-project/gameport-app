package app.gameport.feature.library

import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.FiltersButton
import app.gameport.core.designsystem.component.GlassDropdown
import app.gameport.core.designsystem.component.ListToolbar
import app.gameport.core.designsystem.component.TOOL_HEIGHT
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.model.LibrarySort

/** The search, the tabs, the order and the filters of the library, with how many games are listed. */
@Composable
internal fun LibraryToolbar(
    state: LibraryUiState.Content,
    onQueryChanged: (String) -> Unit,
    onTabSelected: (LibraryTab) -> Unit,
    onSortSelected: (LibrarySort) -> Unit,
    onOpenFilters: () -> Unit,
) {
    ListToolbar(
        query = state.query,
        onQueryChange = onQueryChanged,
        placeholder = stringResource(R.string.library_search_hint),
        count = pluralStringResource(R.plurals.library_count, state.allGames.size, state.allGames.size),
        searchModifier = Modifier.tourTarget(TourIds.HOME_SEARCH),
        header = if (state.isScanning) ({ ScanStatus(state.scanProgress) }) else null,
    ) {
        if (state.showTabs) KindTabs(state.tab, onTabSelected, height = TOOL_HEIGHT)
        GlassDropdown(LibrarySort.entries, state.appearance.sort, { stringResource(sortLabel(it)) }, onSortSelected, Modifier.height(TOOL_HEIGHT), icon = Icons.AutoMirrored.Filled.Sort, chevron = false)
        FiltersButton(stringResource(R.string.library_filters), state.filters.activeCount, onOpenFilters, Modifier.tourTarget(TourIds.HOME_FILTERS))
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
