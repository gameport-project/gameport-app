package app.gameport.feature.store

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.PanelChoices
import app.gameport.core.designsystem.component.PanelGroup
import app.gameport.core.designsystem.R as DesignR

/** The groups of the filters, in the order they are read two by two: what only exists on some devices or accounts is left out. */
internal fun storeFilterGroups(state: StoreUiState.Content, actions: StoreActions): List<@Composable () -> Unit> = buildList {
    val filters = state.filters
    if (state.vrDevice) add {
        Exclusive(R.string.store_group_display, filters, actions, listOf(R.string.store_all to null, R.string.store_filter_vr to StoreFilter.VR, R.string.store_tab_flat to StoreFilter.FLAT))
    }
    add {
        Exclusive(
            R.string.store_group_availability, filters, actions,
            listOf(R.string.store_all to null, R.string.store_avail_installable to StoreFilter.INSTALLABLE, R.string.store_avail_future to StoreFilter.FUTURE),
        )
    }
    add {
        Exclusive(R.string.store_group_library, filters, actions, listOf(R.string.store_all to null, R.string.store_lib_owned to StoreFilter.OWNED, R.string.store_lib_not_owned to StoreFilter.NOT_OWNED))
    }
    add {
        Exclusive(
            DesignR.string.compat_filter_title, filters, actions,
            listOf(
                DesignR.string.compat_filter_all to null, DesignR.string.compat_filter_yes to StoreFilter.COMPATIBLE,
                DesignR.string.compat_filter_no to StoreFilter.INCOMPATIBLE, DesignR.string.compat_filter_unreported to StoreFilter.UNREPORTED,
            ),
            unreported = state.withoutReports,
        )
    }
    add {
        Exclusive(R.string.store_group_price, filters, actions, listOf(R.string.store_all to null, R.string.store_price_free to StoreFilter.FREE, R.string.store_price_paid to StoreFilter.PAID))
    }
    if (state.adultFilter) add {
        Exclusive(R.string.store_group_adult, filters, actions, listOf(R.string.store_all to null, R.string.store_adult_only to StoreFilter.ADULT, R.string.store_adult_hidden to StoreFilter.NOT_ADULT))
    }
    add {
        PanelChoices(stringResource(R.string.store_group_types)) {
            FilterPill(stringResource(R.string.store_all), filters.types.isEmpty(), { filters.types.forEach(actions.onTypeToggled) })
            state.typeOptions.forEach { option -> FilterPill(typeName(option.type), option.type in filters.types, { actions.onTypeToggled(option.type) }) }
        }
    }
    add {
        PanelChoices(stringResource(R.string.store_group_language_support)) {
            LanguageKind.entries.forEach { kind ->
                val label = when (kind) {
                    LanguageKind.ALL -> R.string.store_all
                    LanguageKind.TEXT -> R.string.store_language_text
                    LanguageKind.VOICE -> R.string.store_language_voice
                    LanguageKind.SUBTITLES -> R.string.store_language_subtitles
                }
                FilterPill(stringResource(label), kind == filters.languageKind, { actions.onLanguageKindChosen(kind) })
            }
        }
    }
    add {
        PanelGroup(stringResource(R.string.store_group_languages)) {
            MultiSelect(
                placeholder = stringResource(R.string.store_pick_languages),
                options = state.languageOptions.map { Option(it.code, "${languageName(it.code)} (${it.games})", languageName(it.code)) },
                selected = filters.languages,
                onToggle = actions.onLanguageToggled,
            )
        }
    }
    add {
        PanelGroup(stringResource(R.string.store_group_genres)) {
            MultiSelect(
                placeholder = stringResource(R.string.store_pick_genres),
                options = state.tagOptions.map { Option(it.id.toString(), "${it.name} (${it.games})", it.name) },
                selected = filters.tags.map { it.toString() }.toSet(),
                onToggle = { actions.onTagToggled(it.toInt()) },
            )
        }
    }
}

/** Choices that exclude each other, the first one standing for none of them. */
@Composable
private fun Exclusive(title: Int, filters: StoreFilters, actions: StoreActions, choices: List<Pair<Int, StoreFilter?>>, unreported: Int = 0) {
    val group = choices.mapNotNull { it.second }.toSet()
    PanelChoices(stringResource(title)) {
        choices.forEach { (label, filter) ->
            val text = if (filter == StoreFilter.UNREPORTED) stringResource(label, unreported) else stringResource(label)
            FilterPill(text, if (filter == null) filters.quick.none { it in group } else filter in filters.quick, { actions.onGroupChosen(group, filter) })
        }
    }
}
