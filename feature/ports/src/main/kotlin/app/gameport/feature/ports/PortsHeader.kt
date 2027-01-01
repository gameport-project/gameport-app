package app.gameport.feature.ports

import app.gameport.core.designsystem.component.card.platformName
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.FiltersButton
import app.gameport.core.designsystem.component.ListToolbar
import app.gameport.core.designsystem.component.SectionTab
import app.gameport.core.designsystem.component.SectionTabs

/** What stands above the covers: the guest's [title] when given, the search with the filters, the tabs and the count. */
@Composable
internal fun PortsToolbar(
    ui: PortsUi,
    tabs: List<String>,
    tab: String,
    onTab: (String) -> Unit,
    onQuery: (String) -> Unit,
    onFilters: () -> Unit,
    title: (@Composable () -> Unit)?,
    count: String,
) {
    ListToolbar(
        query = ui.filters.query,
        onQueryChange = onQuery,
        placeholder = stringResource(R.string.ports_search_hint),
        count = count,
        top = title,
        tabs = { SectionTabs(tabs.map { sectionTab(it) }, tabs.indexOf(tab), { onTab(tabs[it]) }) },
    ) {
        FiltersButton(stringResource(R.string.ports_filters), ui.filters.activeCount, onFilters)
    }
}

/** All, installed, with a game of Steam, the consoles, then the emulators when there are any. */
internal fun tabsOf(ui: PortsUi): List<String> =
    listOf(PortTab.ALL, PortTab.INSTALLED, PortTab.STEAM) + ui.consoles + listOfNotNull(PortTab.EMULATORS.takeIf { ui.hasEmulators })

@Composable
private fun sectionTab(id: String): SectionTab = when (id) {
    PortTab.ALL -> SectionTab(stringResource(R.string.ports_all), Icons.Outlined.GridView)
    PortTab.INSTALLED -> SectionTab(stringResource(R.string.ports_filter_installed), Icons.Outlined.SportsEsports)
    PortTab.STEAM -> SectionTab(stringResource(app.gameport.core.designsystem.R.string.platform_pc_steam), Icons.Outlined.Cloud)
    PortTab.EMULATORS -> SectionTab(stringResource(R.string.ports_tab_emulators), Icons.Outlined.SportsEsports)
    PortTab.PC -> SectionTab(stringResource(app.gameport.core.designsystem.R.string.platform_pc_other), Icons.Outlined.DesktopWindows)
    else -> SectionTab(platformName(id), Icons.Outlined.SportsEsports)
}
