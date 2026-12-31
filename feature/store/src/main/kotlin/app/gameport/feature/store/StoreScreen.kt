package app.gameport.feature.store

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.PillTabs
import app.gameport.core.designsystem.shell.PageBackdrop
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.TourKind

/** From this height of the window, the search and the switches stay in place above the games. */
private const val PINNED_HEADER_MIN_HEIGHT = 700

/** Under this width of the window, the tools of the search go under it. */
private const val TOOLBAR_ONE_LINE_WIDTH = 700

/** What the list of the store can ask for. */
internal class StoreActions(
    val onQueryChanged: (String) -> Unit,
    val onSortChosen: (StoreSort) -> Unit,
    val onViewModeChosen: (StoreViewMode) -> Unit,
    val onListColumnsToggled: () -> Unit,
    val onListColumnsChosen: (Int) -> Unit,
    val onGroupChosen: (Set<StoreFilter>, StoreFilter?) -> Unit,
    val onCompatFilterRemoved: () -> Unit,
    val onLanguageKindChosen: (LanguageKind) -> Unit,
    val onLanguageToggled: (String) -> Unit,
    val onTagToggled: (Int) -> Unit,
    val onTypeToggled: (String) -> Unit,
    val onReset: () -> Unit,
    val onKeepToggled: () -> Unit,
    val onGameClick: (Int) -> Unit,
    val onStoreGame: (Int) -> Unit,
)

/**
 * The Steam games that have an Android version. A game of the library opens its own page; any other opens the page of the store, which sends to Steam. The section is
 * left by the navigation of the header, so [onBack] has no arrow of its own here.
 */
@Composable
fun StoreScreen(@Suppress("UNUSED_PARAMETER") onBack: () -> Unit, onGameClick: (Int) -> Unit, onStoreGame: (Int) -> Unit, viewModel: StoreViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onGameClick, onStoreGame) {
        StoreActions(
            viewModel::onQueryChanged, { viewModel.onSortChosen(it) }, viewModel::onViewModeChosen, { viewModel.onListColumnsToggled() }, viewModel::onListColumnsChosen,
            { group, chosen -> viewModel.onGroupChosen(group, chosen) }, { viewModel.onCompatFilterRemoved() }, { viewModel.onLanguageKindChosen(it) },
            { viewModel.onLanguageToggled(it) }, { viewModel.onTagToggled(it) }, { viewModel.onTypeToggled(it) }, { viewModel.onReset() }, viewModel::onKeepToggled,
            onGameClick, onStoreGame,
        )
    }
    StoreContent(state, actions)
}

@Composable
internal fun StoreContent(state: StoreUiState, actions: StoreActions) {
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var pointed by remember { mutableStateOf<AndroidApp?>(null) }
    val gridState = rememberLazyGridState()
    val content = state as? StoreUiState.Content
    if (content?.backdrop == true) PageBackdrop { ArtBackdrop(pointed, content.backdropStrength) }
    StoreHelpAction(TourKind.STORE)
    Box(Modifier.fillMaxSize()) {
        Scaffold { padding ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                val compact = maxWidth < Dimens.CompactWidth
                val side = if (compact) Dimens.PageSideCompact else Dimens.PageSide
                Column(Modifier.fillMaxSize().padding(start = side, end = side, top = Dimens.PageTop)) {
                    when (state) {
                        StoreUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        StoreUiState.Unavailable -> EmptyState(stringResource(R.string.store_unavailable))
                        is StoreUiState.Content -> {
                            // On a short window the search and the switches scroll with the games, which would otherwise have no room left.
                            val pinned = LocalConfiguration.current.screenHeightDp >= PINNED_HEADER_MIN_HEIGHT
                            val header: @Composable () -> Unit = { ListHeader(state, actions, onFilters = { panelOpen = true }) }
                            if (pinned) header()
                            StoreResults(
                                state, actions, gridState,
                                onPointed = { app, on -> if (on) pointed = app else if (pointed?.appid == app.appid) pointed = null },
                                header = header.takeIf { !pinned },
                            )
                            // Outside the header, so the tour still finds them once the header has scrolled away.
                            StoreTourDemos(state.viewMode, state.listColumns, actions)
                        }
                    }
                }
            }
        }
        content?.let { StoreFilterPanel(panelOpen, it, actions, onClose = { panelOpen = false }) }
    }
}

/** What stands above the games: the VR switch, the search and its tools, the three switches and the count. */
@Composable
private fun ListHeader(state: StoreUiState.Content, actions: StoreActions, onFilters: () -> Unit) {
    val width = LocalConfiguration.current.screenWidthDp
    val tab = tabOf(state)
    Column {
        if (state.vrDevice) DisplayTabs(tab, actions, Modifier.padding(bottom = Dimens.BlockGap))
        StoreToolbar(state, actions, wrapped = width < TOOLBAR_ONE_LINE_WIDTH, onFilters)
        StateFilters(state, narrow = width < Dimens.CompactWidth.value, actions.onGroupChosen)
        val count = countText(state)
        if (count.isNotEmpty()) {
            Text(
                if (state.vrDevice) tabName(tab) + " \u00b7 " + count else count,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

private fun tabOf(state: StoreUiState.Content): Int = when {
    StoreFilter.VR in state.filters.quick -> 1
    StoreFilter.FLAT in state.filters.quick -> 2
    else -> 0
}

@Composable
private fun tabName(tab: Int): String = stringResource(listOf(R.string.store_tab_all, R.string.store_filter_vr, R.string.store_tab_flat)[tab])

/** The VR / flat / all switch, on a device with VR. */
@Composable
private fun DisplayTabs(tab: Int, actions: StoreActions, modifier: Modifier) {
    PillTabs(
        labels = listOf(tabName(0), tabName(1), tabName(2)),
        selectedIndex = tab,
        onSelect = { actions.onGroupChosen(setOf(StoreFilter.VR, StoreFilter.FLAT), listOf(null, StoreFilter.VR, StoreFilter.FLAT)[it]) },
        modifier = modifier.width(240.dp).tourTarget(TourIds.STORE_TABS),
        height = Dimens.Control,
    )
}
