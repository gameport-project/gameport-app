package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortFilters
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PanelGroup
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SidePanel
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes

/** The filters of the store: where the files come from, the kind of port, and the switches. The list behind follows each choice. */
@Composable
internal fun FiltersPanel(open: Boolean, ui: PortsUi, onChange: (PortFilters) -> Unit, onClose: () -> Unit) {
    val filters = ui.filters
    SidePanel(
        open = open,
        title = stringResource(R.string.ports_filters_title),
        closeLabel = stringResource(app.gameport.core.designsystem.R.string.compat_detail_close),
        onClose = onClose,
        buttons = {
            if (filters.activeCount > 0) {
                PillButton(stringResource(R.string.ports_filters_clear), Icons.Filled.Refresh, { onChange(PortFilters()) }, Modifier.weight(1f).focusRing(Shapes.Pill), height = TOUCH)
            }
            PillButton(stringResource(R.string.ports_filters_done), Icons.Filled.Check, onClose, Modifier.weight(1f).focusRing(Shapes.Pill), kind = ButtonKind.PRIMARY, height = TOUCH)
        },
    ) {
        Choices(stringResource(R.string.ports_filter_source)) {
            ui.platforms.forEach { id ->
                val on = id in filters.platforms
                FilterChip(platformName(id), on, sourceColor(id)) { onChange(filters.copy(platforms = if (on) filters.platforms - id else filters.platforms + id)) }
            }
        }
        // Only shown when the catalog has more than one brand: a single one is no choice.
        if (ui.families.size > 1) Choices(stringResource(R.string.ports_filter_device)) {
            ui.families.forEach { id ->
                val on = id in filters.families
                FilterChip(stringResource(brandName(id)), on, brandColor(id)) { onChange(filters.copy(families = if (on) filters.families - id else filters.families + id)) }
            }
        }
        Choices(stringResource(R.string.ports_filter_category)) {
            ui.categories.forEach { id ->
                val on = id in filters.categories
                FilterChip(stringResource(categoryName(id)), on, PortColors.Source, Color.White) {
                    onChange(filters.copy(categories = if (on) filters.categories - id else filters.categories + id))
                }
            }
        }
        Switch(stringResource(R.string.ports_filter_verified), filters.onlyVerified) { onChange(filters.copy(onlyVerified = it)) }
        Switch(stringResource(R.string.ports_filter_owned), filters.onlyOwned) { onChange(filters.copy(onlyOwned = it)) }
        Switch(stringResource(R.string.ports_filter_ready), filters.onlyReady) { onChange(filters.copy(onlyReady = it)) }
        Switch(stringResource(R.string.ports_filter_installed), filters.onlyInstalled) { onChange(filters.copy(onlyInstalled = it)) }
    }
}

@Composable
private fun Switch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    SwitchRow(label, checked, onChange, Modifier.focusRing(Shapes.Card))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(title: String, content: @Composable () -> Unit) {
    PanelGroup(title) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}
