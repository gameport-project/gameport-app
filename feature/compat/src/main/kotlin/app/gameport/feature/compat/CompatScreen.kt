package app.gameport.feature.compat

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.CAPITAL_HEIGHT
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.DeviceLine
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.GlassSearchField
import app.gameport.core.designsystem.component.VerdictChip
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.component.mark
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.designsystem.theme.pageSide
import app.gameport.core.model.CompatRules

/**
 * What the players say of each game, device by device: the numbers behind the marks on the covers of the home. A game of the account opens its own
 * page, a game the account does not have opens the page of the store.
 */
@Composable
fun CompatScreen(onBack: () -> Unit, onGameClick: (Int) -> Unit, onUnownedClick: (Int) -> Unit, viewModel: CompatViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CompatContent(state, onBack, viewModel::onQueryChanged, viewModel::onFilterChosen) { entry ->
        if (entry.inLibrary) onGameClick(entry.counts.appId) else onUnownedClick(entry.counts.appId)
    }
}

@Composable
private fun CompatContent(state: CompatUiState, onBack: () -> Unit, onQueryChanged: (String) -> Unit, onFilterChosen: (CompatFilter) -> Unit, onEntry: (CompatEntry) -> Unit) {
    Scaffold { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = pageSide(maxWidth)
            Column(Modifier.fillMaxSize().padding(start = side, end = side, top = Dimens.PageTop), verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                CompatHeader(onBack, stringResource(R.string.compat_subtitle))
                when (state) {
                    CompatUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    CompatUiState.Unavailable -> EmptyState(stringResource(R.string.compat_unavailable))
                    is CompatUiState.Content -> CompatList(state, onQueryChanged, onFilterChosen, onEntry)
                }
            }
        }
    }
}

@Composable
private fun CompatList(state: CompatUiState.Content, onQueryChanged: (String) -> Unit, onFilterChosen: (CompatFilter) -> Unit, onEntry: (CompatEntry) -> Unit) {
    GlassSearchField(
        value = state.query,
        onValueChange = onQueryChanged,
        placeholder = stringResource(R.string.compat_search_hint),
        modifier = Modifier.fillMaxWidth().tourTarget(TourIds.TABLE_SEARCH),
    )
    Row(Modifier.horizontalScroll(rememberScrollState()).tourTarget(TourIds.TABLE_FILTERS), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VerdictFilter(CompatFilter.WORKS, state.filter, R.string.compat_filter_works, Glyph.CHECK, OkGreen, onFilterChosen)
        VerdictFilter(CompatFilter.FAILS, state.filter, R.string.compat_filter_fails, Glyph.CROSS, HideRed, onFilterChosen)
    }
    if (state.entries.isEmpty()) {
        EmptyState(stringResource(if (state.query.isBlank()) R.string.compat_empty else R.string.compat_no_match))
    } else {
        // Two columns where the screen is wide, one where it is not. Cards are laid in rows of one height, so that a card unfolded
        // stretches its neighbour; the bottom margin matches the top one.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = maxOf(1, ((maxWidth + CARD_GAP) / (CARD_MIN_WIDTH + CARD_GAP)).toInt())
            LazyColumn(contentPadding = PaddingValues(bottom = Dimens.PageBottom), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                items(state.entries.chunked(columns), key = { row -> row.first().counts.appId }) { row ->
                    val firstRow = row.first().counts.appId == state.entries.first().counts.appId
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                        row.forEach { entry ->
                            CompatCard(entry, state.deviceKind, Modifier.weight(1f).fillMaxHeight(), first = firstRow && entry === row.first()) { onEntry(entry) }
                        }
                        // The last row keeps the width of its cards.
                        repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** A game of the table: the numbers for the device in hand, and on request for the others. */
@Composable
private fun CompatCard(entry: CompatEntry, deviceKind: String, modifier: Modifier, first: Boolean = false, onClick: () -> Unit) {
    val shape = Shapes.Card
    val appId = entry.counts.appId
    var showAll by rememberSaveable(appId) { mutableStateOf(false) }
    // What the players of this kind of device say: the colour of the outline and the label at the bottom right.
    val verdict = CompatRules.of(entry.counts, deviceKind)
    val outline = verdict?.let { mark(it.level).first }
    val devices = devicesOf(entry.counts, deviceKind)
    val others = devices.filter { it.first != deviceKind }
    Row(
        modifier
            .then(if (first) Modifier.tourTarget(TourIds.TABLE_CARD) else Modifier)
            .focusRing(shape)
            .glass(shape)
            .then(if (outline != null) Modifier.border(1.5.dp, outline.copy(alpha = 0.85f), shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CoverThumb(entry.art, width = 64.dp)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                entry.name ?: stringResource(R.string.compat_unknown_game, appId),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                pluralStringResource(R.plurals.compat_answers, entry.players, entry.players),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            // The device in hand always shows, with the small arrow that unfolds the others; the arrow is there on every card, greyed when there are none.
            devices.filter { it.first == deviceKind || showAll }.forEach { (kind, own) ->
                DeviceLine(
                    entry.counts, kind, own, mine = kind == deviceKind,
                    trailing = if (kind == deviceKind) {
                        { UnfoldButton(open = showAll, enabled = others.isNotEmpty(), onClick = { showAll = !showAll }, modifier = if (first) Modifier.tourTarget(TourIds.TABLE_UNFOLD) else Modifier) }
                    } else null,
                )
            }
            // The label stays at the bottom right, whatever the height the card takes.
            Spacer(Modifier.weight(1f))
            // Nothing is reserved for a label a game that has no verdict yet does not have.
            if (verdict != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f))
                    VerdictChip(verdict.level, deviceKind)
                }
            }
        }
    }
}

/** A small arrow, beside the device in hand, that unfolds the numbers for the other devices; it points up while they are shown. */
@Composable
private fun UnfoldButton(open: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.minimumInteractiveComponentSize().size(28.dp)) {
        Icon(
            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = stringResource(if (open) R.string.compat_hide_others else R.string.compat_show_others),
            modifier = Modifier.size(22.dp),
            tint = if (enabled) LocalContentColor.current else LocalContentColor.current.copy(alpha = 0.3f),
        )
    }
}

/** A quick filter: its mark is always in its colour, and the whole pill takes the colour while the filter is on; touching it again takes it off. */
@Composable
private fun VerdictFilter(filter: CompatFilter, chosen: CompatFilter, label: Int, glyph: Glyph, colour: Color, onChosen: (CompatFilter) -> Unit) {
    val capitals = with(LocalDensity.current) { (MaterialTheme.typography.labelLarge.fontSize * CAPITAL_HEIGHT).toDp() }
    FilterPill(stringResource(label), chosen == filter, { onChosen(filter) }, accent = colour, leading = { CompatGlyph(glyph, colour, capitals) })
}

private val CARD_MIN_WIDTH = 360.dp
private val CARD_GAP = 12.dp
