package app.gameport.feature.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.PanelGroup
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.PillTabs
import app.gameport.core.designsystem.component.SidePanel
import app.gameport.core.designsystem.theme.Dimens

/** The filters that do not fit on a row of chips: the languages (in the text, the voices or the subtitles), the price, the adult content, the types and the genres. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreFilterPanel(open: Boolean, state: StoreUiState.Content, actions: StoreActions, quickFilters: Boolean, onClose: () -> Unit) {
    SidePanel(
        open = open,
        title = stringResource(R.string.store_filters),
        closeLabel = stringResource(R.string.store_close),
        onClose = onClose,
        buttons = {
            // Side by side when both labels fit, one under the other otherwise.
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(R.string.store_reset), Icons.Filled.Refresh, actions.onReset, enabled = !state.filters.isEmpty)
                if (state.kept) {
                    PillButton(stringResource(R.string.store_kept), Icons.Filled.Check, actions.onKeepToggled, kind = ButtonKind.PRIMARY)
                } else {
                    PillButton(stringResource(R.string.store_keep), Icons.Filled.BookmarkAdd, actions.onKeepToggled, enabled = !state.filters.isEmpty)
                }
            }
        },
    ) {
        // The switches that stand above the list in a larger window.
        if (quickFilters) {
            if (state.vrDevice) DisplayTabs(tabOf(state), actions, Modifier)
            StateFilters(state, narrow = true, actions.onGroupChosen)
        }
        PanelGroup(stringResource(R.string.store_group_languages)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LanguageKind.entries.forEach { kind ->
                        GlassChip(
                            label = stringResource(
                                when (kind) {
                                    LanguageKind.TEXT -> R.string.store_language_text
                                    LanguageKind.VOICE -> R.string.store_language_voice
                                    LanguageKind.SUBTITLES -> R.string.store_language_subtitles
                                },
                            ),
                            onClick = { actions.onLanguageKindChosen(kind) },
                            accent = if (kind == state.filters.languageKind) MaterialTheme.colorScheme.primary else null,
                        )
                    }
                }
                MultiSelect(
                    placeholder = stringResource(R.string.store_pick_languages),
                    options = state.languageOptions.map { Option(it.code, "${languageName(it.code)} (${it.games})", languageName(it.code)) },
                    selected = state.filters.languages,
                    onToggle = actions.onLanguageToggled,
                )
            }
        }
        PanelGroup(stringResource(R.string.store_group_price)) {
            ExclusiveTabs(
                state.filters, listOf(R.string.store_all to null, R.string.store_price_free to StoreFilter.FREE, R.string.store_price_paid to StoreFilter.PAID), actions,
            )
        }
        if (state.adultFilter) {
            PanelGroup(stringResource(R.string.store_group_adult)) {
                ExclusiveTabs(
                    state.filters, listOf(R.string.store_all to null, R.string.store_adult_only to StoreFilter.ADULT, R.string.store_adult_hidden to StoreFilter.NOT_ADULT), actions,
                )
            }
        }
        PanelGroup(stringResource(R.string.store_group_types)) {
            MultiSelect(
                placeholder = stringResource(R.string.store_pick_types),
                options = state.typeOptions.map { Option(it.type, "${typeName(it.type)} (${it.games})", typeName(it.type)) },
                selected = state.filters.types,
                onToggle = actions.onTypeToggled,
            )
        }
        PanelGroup(stringResource(R.string.store_group_genres)) {
            MultiSelect(
                placeholder = stringResource(R.string.store_pick_genres),
                options = state.tagOptions.map { Option(it.id.toString(), "${it.name} (${it.games})", it.name) },
                selected = state.filters.tags.map { it.toString() }.toSet(),
                onToggle = { actions.onTagToggled(it.toInt()) },
            )
        }
    }
}

@Composable
private fun ExclusiveTabs(filters: StoreFilters, choices: List<Pair<Int, StoreFilter?>>, actions: StoreActions) {
    PillTabs(
        labels = choices.map { stringResource(it.first) },
        selectedIndex = choices.indexOfFirst { (_, filter) -> filter != null && filter in filters.quick }.coerceAtLeast(0),
        onSelect = { actions.onGroupChosen(choices.mapNotNull { it.second }.toSet(), choices[it].second) },
        modifier = Modifier.fillMaxWidth(),
        height = Dimens.ControlSmall + 2.dp,
        textStyle = MaterialTheme.typography.labelMedium,
    )
}
