package app.gameport.feature.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.PillTabs
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens

/** Three switches on one low row: what can be installed, what the account has, and what works on this device. "All" is each one's first position, and it lists the games nobody rated too. With [oneLine], inside a line that scrolls sideways. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StateFilters(state: StoreUiState.Content, narrow: Boolean, onChosen: (Set<StoreFilter>, StoreFilter?) -> Unit, oneLine: Boolean = false) {
    // The three switches have the width their labels need. When the window is too narrow for all of them on one line, the last goes to the next line, instead of being squeezed until
    // its labels are cut and run together.
    FlowRow(
        (if (oneLine) Modifier else Modifier.fillMaxWidth().padding(bottom = Dimens.BlockGap)).tourTarget(TourIds.STORE_STATE),
        horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StateSwitch(
            state.filters,
            listOf(R.string.store_all to null, R.string.store_avail_installable to StoreFilter.INSTALLABLE, R.string.store_avail_future to StoreFilter.FUTURE),
            310.dp,
            narrow,
            onChosen,
            oneLine = oneLine,
        )
        StateSwitch(
            state.filters,
            listOf(R.string.store_all to null, R.string.store_lib_owned to StoreFilter.OWNED, R.string.store_lib_not_owned to StoreFilter.NOT_OWNED),
            310.dp,
            narrow,
            onChosen,
            oneLine = oneLine,
        )
        StateSwitch(
            state.filters,
            listOf(
                R.string.store_compat_all to null, R.string.store_compat_yes to StoreFilter.COMPATIBLE,
                R.string.store_compat_no to StoreFilter.INCOMPATIBLE, R.string.store_compat_unreported to StoreFilter.UNREPORTED,
            ),
            440.dp,
            narrow,
            onChosen,
            unreported = state.withoutReports,
            oneLine = oneLine,
        )
    }
}

/**
 * One switch among filters that exclude each other. With [unreported], the labels are of very different lengths, and each tab takes what its label needs. On a
 * [narrow] window, where tabs would cut their labels, the choices are chips that go to the next line.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StateSwitch(
    filters: StoreFilters,
    choices: List<Pair<Int, StoreFilter?>>,
    width: Dp,
    narrow: Boolean,
    onChosen: (Set<StoreFilter>, StoreFilter?) -> Unit,
    unreported: Int? = null,
    oneLine: Boolean = false,
) {
    val labels = choices.map { (label, filter) -> if (filter == StoreFilter.UNREPORTED) stringResource(label, unreported ?: 0) else stringResource(label) }
    val selected = choices.indexOfFirst { (_, filter) -> filter != null && filter in filters.quick }.coerceAtLeast(0)
    val choose = { index: Int -> onChosen(choices.mapNotNull { it.second }.toSet(), choices[index].second) }
    if (narrow) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { index, label ->
                FilterPill(label, index == selected, { choose(index) })
            }
        }
    } else {
        PillTabs(
            labels = labels,
            selectedIndex = selected,
            onSelect = choose,
            modifier = if (oneLine) Modifier.width(width) else Modifier.widthIn(max = width).fillMaxWidth(),
            height = Dimens.ControlSmall + 2.dp,
            textStyle = MaterialTheme.typography.labelMedium,
            fitLabels = unreported != null,
        )
    }
}
