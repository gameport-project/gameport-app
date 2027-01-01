package app.gameport.feature.ports

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.PortFilters
import app.gameport.core.catalog.SourcePlatform
import app.gameport.core.designsystem.component.FiltersButton
import app.gameport.core.designsystem.component.ListToolbar
import app.gameport.core.designsystem.component.SectionTab
import app.gameport.core.designsystem.component.SectionTabs

/** What stands above the covers: the guest's [title] when given, the search with the filters, the platforms and how many covers are listed. */
@Composable
internal fun PortsToolbar(
    ui: PortsUi,
    onQuery: (String) -> Unit,
    onChange: (PortFilters) -> Unit,
    onTogglePlatform: (String) -> Unit,
    onFilters: () -> Unit,
    title: (@Composable () -> Unit)?,
) {
    ListToolbar(
        query = ui.filters.query,
        onQueryChange = onQuery,
        placeholder = stringResource(R.string.ports_search_hint),
        count = pluralStringResource(R.plurals.ports_count, ui.shown.size, ui.shown.size),
        header = title,
        // The platforms the files come from, one tap each: the first thing to know about a port.
        tabs = if (ui.platforms.size > 1) ({ PlatformTabs(ui, onChange, onTogglePlatform) }) else null,
    ) {
        FiltersButton(stringResource(R.string.ports_filters), ui.filters.activeCount, onFilters)
    }
}

@Composable
private fun PlatformTabs(ui: PortsUi, onChange: (PortFilters) -> Unit, onTogglePlatform: (String) -> Unit) {
    val all = SectionTab(stringResource(R.string.ports_all), Icons.Outlined.GridView)
    val tabs = ui.platforms.map { SectionTab(platformName(it), platformIcon(it)) }
    val chosen = ui.platforms.mapIndexedNotNull { index, id -> (index + 1).takeIf { id in ui.filters.platforms } }.toSet()
    SectionTabs(listOf(all) + tabs, chosen.ifEmpty { setOf(0) }, { index ->
        if (index == 0) onChange(ui.filters.copy(platforms = emptySet())) else onTogglePlatform(ui.platforms[index - 1])
    })
}

/** The platforms chosen after a shoulder button moved [step] tabs from the first chosen one, "all" being the first tab. It stops at both ends. */
internal fun steppedPlatforms(platforms: List<String>, chosen: Set<String>, step: Int): Set<String> {
    val from = platforms.indexOfFirst { it in chosen } + 1
    val to = (from + step).coerceIn(0, platforms.size)
    return if (to == from) chosen else setOfNotNull(platforms.getOrNull(to - 1))
}

private fun platformIcon(id: String) = when (id) {
    SourcePlatform.PC_STEAM -> Icons.Outlined.Cloud
    SourcePlatform.PC_OTHER -> Icons.Outlined.DesktopWindows
    else -> Icons.Outlined.SportsEsports
}
