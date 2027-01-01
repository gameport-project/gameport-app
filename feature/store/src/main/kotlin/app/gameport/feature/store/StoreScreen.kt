package app.gameport.feature.store

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import app.gameport.core.designsystem.shell.HeaderHelp
import app.gameport.core.designsystem.component.RING_ROOM
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.SectionTab
import app.gameport.core.designsystem.component.SectionTabs
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.shell.ShellArtwork
import app.gameport.core.model.ArtSlot
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.TourKind

/** Under this height of the window, what stands above the games takes as few lines as it can, to leave them room. */
private const val SHORT_WINDOW_HEIGHT = 700

/** Under this width of the window, the tools of the search go under it. */
private const val TOOLBAR_ONE_LINE_WIDTH = 700

/** A small window (a phone, upright or on its side) keeps only the search, the order and the view above the games; the switches go in the panel of the filters. */
@Composable
private fun smallWindow(): Boolean = windowSize().let { it.compact || it.height < SMALL_WINDOW_HEIGHT.dp }

private const val SMALL_WINDOW_HEIGHT = 480

/** Between what stands above the games. */
internal val STORE_GAP = 16.dp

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
    /** Puts a game on the wishlist of the account, or takes it off. */
    val onToggleWish: (Int) -> Unit = {},
    /** A card is pointed at: what its lines need and the list does not hold is read. */
    val onHighlight: (Int) -> Unit = {},
)

/** What the cards show that the list itself does not hold: the wishlist and the lowest prices read so far. */
internal class StoreCardExtras(val wished: Set<Int> = emptySet(), val lowest: Map<Int, String> = emptyMap())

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
            onGameClick, onStoreGame, viewModel::onToggleWish, viewModel::onCardHighlighted,
        )
    }
    val wished by viewModel.wished.collectAsStateWithLifecycle()
    val lowest by viewModel.lowest.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.onShown() }
    LaunchedEffect(viewModel) {
        viewModel.wishFailures.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    StoreContent(state, actions, StoreCardExtras(wished, lowest))
}

@Composable
internal fun StoreContent(state: StoreUiState, actions: StoreActions, extras: StoreCardExtras = StoreCardExtras()) {
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var pointed by remember { mutableStateOf<AndroidApp?>(null) }
    val gridState = rememberLazyGridState()
    val content = state as? StoreUiState.Content
    if (content?.backdrop == true) ShellArtwork(pointed?.art(ArtSlot.BANNER, ArtSlot.HEADER, ArtSlot.COVER))
    HeaderHelp(TourKind.STORE)
    Box(Modifier.fillMaxSize()) {
        Scaffold { padding ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                val compact = maxWidth < Dimens.CompactWidth
                val side = if (compact) Dimens.PageSideCompact else Dimens.PageSide
                Column(Modifier.fillMaxSize().padding(start = side - RING_ROOM, end = side - RING_ROOM, top = Dimens.PageTop)) {
                    when (state) {
                        StoreUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        StoreUiState.Unavailable -> EmptyState(stringResource(R.string.store_unavailable), Modifier.padding(horizontal = RING_ROOM))
                        is StoreUiState.Content -> {
                            ListHeader(state, actions, onFilters = { panelOpen = true })
                            StoreResults(
                                state, actions, gridState,
                                onPointed = { app, on -> if (on) pointed = app else if (pointed?.appid == app.appid) pointed = null },
                                extras = extras,
                            )
                            // Outside the header: they act on the page, not on a place in it.
                            StoreTourDemos(state.viewMode, state.listColumns, actions)
                        }
                    }
                }
            }
        }
        content?.let { StoreFilterPanel(panelOpen, it, actions, onClose = { panelOpen = false }) }
    }
}

/** What stands above the games, and stays there: the search and its tools, the tabs, and the count. */
@Composable
private fun ListHeader(state: StoreUiState.Content, actions: StoreActions, onFilters: () -> Unit) {
    val count = countText(state)
    val tab = tabOf(state)
    // What the rows of covers keep for their ring is taken off the room under the header.
    Box(Modifier.padding(start = RING_ROOM, end = RING_ROOM, bottom = 2.dp)) {
        StoreToolbar(
            state, actions, onFilters,
            count = if (tab != 0 && count.isNotEmpty()) tabName(tab) + " \u00b7 " + count else count,
            tabs = { StoreTabs(state.filters, actions, Modifier) },
        )
    }
}

/** The quick ways into the list, each one an existing filter: new this week, on sale, everything, free. */
@Composable
private fun StoreTabs(filters: StoreFilters, actions: StoreActions, modifier: Modifier) {
    val choices = listOf(StoreFilter.NEW, StoreFilter.SALE, null, StoreFilter.FREE)
    val selected = choices.indexOfFirst { it != null && it in filters.quick }.takeIf { it >= 0 } ?: choices.indexOf(null)
    SectionTabs(
        listOf(
            SectionTab(stringResource(R.string.store_filter_new_short), Icons.Outlined.AutoAwesome),
            SectionTab(stringResource(R.string.store_tab_sale), Icons.Outlined.LocalOffer),
            SectionTab(stringResource(R.string.store_all_games), Icons.Outlined.GridView),
            SectionTab(stringResource(R.string.store_price_free), Icons.Outlined.Redeem),
        ),
        selected,
        onSelect = { index ->
            val chosen = choices[index]
            // Free and paid exclude each other.
            actions.onGroupChosen(setOfNotNull(StoreFilter.NEW, StoreFilter.SALE, StoreFilter.FREE, StoreFilter.PAID.takeIf { chosen == StoreFilter.FREE }), chosen)
        },
        modifier = modifier.tourTarget(TourIds.STORE_TABS),
    )
}

internal fun tabOf(state: StoreUiState.Content): Int = when {
    StoreFilter.VR in state.filters.quick -> 1
    StoreFilter.FLAT in state.filters.quick -> 2
    else -> 0
}

@Composable
private fun tabName(tab: Int): String = stringResource(listOf(R.string.store_tab_all, R.string.store_filter_vr, R.string.store_tab_flat)[tab])
