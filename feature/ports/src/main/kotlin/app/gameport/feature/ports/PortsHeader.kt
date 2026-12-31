package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortFilters
import app.gameport.core.catalog.SourcePlatform
import app.gameport.core.designsystem.component.CountBadge
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SearchToolbar
import app.gameport.core.designsystem.component.SectionTab
import app.gameport.core.designsystem.component.SectionTabs
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.theme.Dimens

/** What stands above the covers: the guest's [title] when given, the search with the filters, and the platforms. */
@Composable
internal fun PortsHeader(
    ui: PortsUi,
    onQuery: (String) -> Unit,
    onChange: (PortFilters) -> Unit,
    onTogglePlatform: (String) -> Unit,
    onFilters: () -> Unit,
    title: (@Composable () -> Unit)?,
) {
    val short = windowSize().height < 700.dp
    Column(verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 16.dp)) {
        title?.invoke()
        SearchToolbar(ui.filters.query, onQuery, stringResource(R.string.ports_search_hint)) {
            // The number of filters on the button, so a filter left on is never a mystery.
            Box {
                PillButton(stringResource(R.string.ports_filters), Icons.Filled.FilterList, onFilters, Modifier)
                CountBadge(ui.filters.activeCount, Modifier.align(Alignment.TopEnd))
            }
        }
        // The platforms the files come from, one tap each: the first thing to know about a port.
        if (ui.platforms.size > 1) {
            val all = SectionTab(stringResource(R.string.ports_all), Icons.Outlined.GridView)
            val tabs = ui.platforms.map { SectionTab(platformName(it), platformIcon(it)) }
            val chosen = ui.platforms.mapIndexedNotNull { index, id -> (index + 1).takeIf { id in ui.filters.platforms } }.toSet()
            SectionTabs(listOf(all) + tabs, chosen.ifEmpty { setOf(0) }, { index ->
                if (index == 0) onChange(ui.filters.copy(platforms = emptySet())) else onTogglePlatform(ui.platforms[index - 1])
            })
        }
    }
}

private fun platformIcon(id: String) = when (id) {
    SourcePlatform.PC_STEAM -> Icons.Outlined.Cloud
    SourcePlatform.PC_OTHER -> Icons.Outlined.DesktopWindows
    else -> Icons.Outlined.SportsEsports
}
