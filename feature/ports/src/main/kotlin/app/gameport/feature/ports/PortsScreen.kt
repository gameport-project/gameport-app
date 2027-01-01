package app.gameport.feature.ports

import app.gameport.core.catalog.StoreItem
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.FixedHeaderList
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.icon.GamePortLogo
import app.gameport.core.designsystem.layout.GamepadPage
import app.gameport.core.designsystem.layout.ResetOnChange
import app.gameport.core.designsystem.shell.ShellArtwork
import app.gameport.core.designsystem.shell.ShellShoulderKeys

/**
 * The store of ports for this device: a search, filters, and the covers of the ports. The section is left by the navigation of the header,
 * so [onBack] has no arrow of its own here.
 */
@Composable
fun PortsScreen(@Suppress("UNUSED_PARAMETER") onBack: () -> Unit, onOpenPort: (String, String?) -> Unit, viewModel: PortsViewModel = hiltViewModel()) {
    PortsContent(viewModel, onOpenPort)
}

/** What GamePort opens on without a Steam account: the same store, with the sign-in and the settings one tap away. */
@Composable
fun GuestHomeScreen(onOpenPort: (String, String?) -> Unit, onOpenSettings: () -> Unit, viewModel: PortsViewModel = hiltViewModel(), guest: GuestHomeViewModel = hiltViewModel()) {
    PortsContent(viewModel, onOpenPort) { GuestTitle(guest::onSignIn, onOpenSettings) }
}

/** The list, built as the library, with [title] above the search where the app's header is not shown. The filters open over it. */
@Composable
private fun PortsContent(viewModel: PortsViewModel, onOpenPort: (String, String?) -> Unit, title: (@Composable () -> Unit)? = null) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // A port that nothing can start (removed meanwhile) opens its page instead.
    val play: (StoreItem) -> Unit = { item ->
        viewModel.launchIntent(item)?.let { runCatching { context.startActivity(it) } } ?: onOpenPort(item.entry.manifest.id, item.game?.sourceId)
    }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(PortTab.ALL) }
    // The list of the ports that ask for nothing is a view of the "all" tab, not a tab.
    var free by rememberSaveable { mutableStateOf(false) }
    var highlightedKey by remember(ui.filters.query, ui.filters.needs, chosen, free) { mutableStateOf<String?>(null) }
    val tabs = tabsOf(ui)
    val tab = chosen.takeIf { it in tabs } ?: PortTab.ALL
    val select = { id: String -> free = false; chosen = id }
    val rows = tab == PortTab.ALL && !free && ui.filters.query.isBlank() && !ui.loading && ui.shown.isNotEmpty()
    val items = ui.itemsOf(if (free && tab == PortTab.ALL) PortTab.FREE else tab)
    val gridState = rememberLazyGridState()
    val rowsState = rememberLazyListState()
    // The list changes with the search, the filters and the tab: it starts again from its top.
    ResetOnChange(ui.filters.toString() + tab + free) { gridState.scrollToItem(0) }
    ShellArtwork((items.firstOrNull { it.key == highlightedKey } ?: items.firstOrNull())?.let(::backdropArt))
    ShellShoulderKeys(onPrevious = { select(steppedTab(tabs, tab, -1)) }, onNext = { select(steppedTab(tabs, tab, 1)) })
    BackHandler(enabled = free) { free = false }
    // Nothing is counted while the list loads; the rows of the "all" tab count every port that passes.
    val count = if (ui.loading) "" else pluralStringResource(R.plurals.ports_count, if (rows) ui.shown.size else items.size, if (rows) ui.shown.size else items.size)
    val toolbar: @Composable () -> Unit = { PortsToolbar(ui, tabs, tab, select, viewModel::onQuery, onFilters = { filtersOpen = true }, title, count) }
    // In a Scaffold, as the other pages: that is what gives the text the colors of the application, and keeps a guest's page clear of the system bars.
    Scaffold { padding ->
        GamepadPage(Modifier.padding(padding)) {
            FixedHeaderList(toolbar) {
                if (rows) {
                    PortsRows(ui, rowsState, onOpenPort, onSeeAll = { if (it == PortTab.FREE) free = true else select(it) }, onHighlight = { highlightedKey = it }, onPlay = play)
                } else {
                    PortsGrid(ui, items, gridState, onOpenPort, onHighlight = { highlightedKey = it }, onPlay = play)
                }
            }
            FiltersPanel(filtersOpen, ui, onChange = viewModel::onFilters, onClose = { filtersOpen = false })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuestTitle(onSignIn: () -> Unit, onOpenSettings: () -> Unit) {
    // The buttons go under the title when the window has no room beside it.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GamePortLogo(Modifier.size(36.dp))
            Text(stringResource(R.string.guest_ports_title), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.guest_sign_in), Icons.Outlined.Person, onSignIn, Modifier, kind = ButtonKind.PRIMARY)
            PillButton(stringResource(R.string.guest_settings), Icons.Filled.Settings, onOpenSettings, Modifier)
        }
    }
}

/** The smallest a touch target of these pages is. */
internal val TOUCH = 48.dp
