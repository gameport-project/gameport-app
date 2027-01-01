package app.gameport.feature.ports

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortFilters
import app.gameport.core.catalog.PortNeed
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.PanelChoices
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SidePanel

/** The filters of the store, on top of its tabs: the type of port, what there is to bring, the devices and the version. The list behind follows each choice. */
@Composable
internal fun FiltersPanel(open: Boolean, ui: PortsUi, onChange: (PortFilters) -> Unit, onClose: () -> Unit) {
    val filters = ui.filters
    SidePanel(
        open = open,
        title = stringResource(R.string.ports_filters_title),
        closeLabel = stringResource(app.gameport.core.designsystem.R.string.compat_detail_close),
        onClose = onClose,
        buttons = {
            PillButton(stringResource(R.string.ports_filters_clear), Icons.Filled.Refresh, { onChange(PortFilters()) }, Modifier.weight(1f), height = BUTTON_HEIGHT)
            PillButton(stringResource(R.string.ports_filters_done_count, ui.shown.size), Icons.Filled.Check, onClose, Modifier.weight(1f), kind = ButtonKind.PRIMARY, height = BUTTON_HEIGHT)
        },
    ) {
        if (ui.categories.size > 1 || filters.categories.isNotEmpty()) PanelChoices(stringResource(R.string.ports_filter_type)) {
            ui.categories.forEach { category ->
                val on = category in filters.categories
                FilterPill(stringResource(categoryName(category)), on, { onChange(filters.copy(categories = if (on) filters.categories - category else filters.categories + category)) })
            }
        }
        PanelChoices(stringResource(R.string.ports_filter_needs)) {
            PortNeed.entries.forEach { need ->
                val on = need in filters.needs
                FilterPill(stringResource(needName(need)), on, { onChange(filters.copy(needs = if (on) filters.needs - need else filters.needs + need)) })
            }
        }
        PanelChoices(stringResource(R.string.ports_filter_here)) {
            FilterPill(stringResource(R.string.ports_filter_ready), filters.onlyReady, { onChange(filters.copy(onlyReady = !filters.onlyReady)) })
            if (ui.hasUpdates || filters.onlyUpdates) FilterPill(stringResource(R.string.ports_filter_update), filters.onlyUpdates, { onChange(filters.copy(onlyUpdates = !filters.onlyUpdates)) })
            if (ui.hasVerified || filters.onlyVerified) FilterPill(stringResource(R.string.ports_filter_verified), filters.onlyVerified, { onChange(filters.copy(onlyVerified = !filters.onlyVerified)) })
        }
        if (ui.families.isNotEmpty()) PanelChoices(stringResource(R.string.ports_filter_devices)) {
            if (ui.hasElsewhere || filters.onlyForDevice) FilterPill(stringResource(R.string.ports_filter_this_device), filters.onlyForDevice, { onChange(filters.copy(onlyForDevice = !filters.onlyForDevice)) })
            ui.families.forEach { family ->
                val on = family in filters.families
                FilterPill(familyName(family), on, { onChange(filters.copy(families = if (on) filters.families - family else filters.families + family)) })
            }
        }
        if (ui.hasFlat || filters.forms.isNotEmpty()) PanelChoices(stringResource(R.string.ports_filter_display)) {
            listOf("vr" to R.string.ports_filter_vr, "flat" to R.string.ports_filter_flat).forEach { (form, name) ->
                val on = form in filters.forms
                FilterPill(stringResource(name), on, { onChange(filters.copy(forms = if (on) filters.forms - form else filters.forms + form)) })
            }
        }
        PanelChoices(stringResource(R.string.ports_filter_version)) {
            listOf("released" to R.string.ports_filter_released, "beta" to R.string.ports_filter_beta, "experimental" to R.string.ports_filter_experimental).forEach { (status, name) ->
                val on = status in filters.statuses
                FilterPill(stringResource(name), on, { onChange(filters.copy(statuses = if (on) filters.statuses - status else filters.statuses + status)) })
            }
        }
    }
}

/** A maker's name, the same in every language. */
private fun familyName(family: String) = when (family) {
    "meta" -> "Meta Quest"
    "pico" -> "Pico"
    "samsung" -> "Samsung"
    else -> family.replaceFirstChar { it.uppercase() }
}

private fun needName(need: PortNeed) = when (need) {
    PortNeed.NOTHING -> R.string.ports_filter_nothing
    PortNeed.STEAM_GAME -> R.string.ports_filter_steam_game
    PortNeed.OWN_FILE -> R.string.ports_filter_file
}

private val BUTTON_HEIGHT = 36.dp
