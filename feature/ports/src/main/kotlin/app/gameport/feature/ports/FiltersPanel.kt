package app.gameport.feature.ports

import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.PanelChoices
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
        PanelChoices(stringResource(R.string.ports_filter_source)) {
            ui.platforms.forEach { id ->
                val on = id in filters.platforms
                FilterPill(platformName(id), on, { onChange(filters.copy(platforms = if (on) filters.platforms - id else filters.platforms + id)) }, accent = sourceColor(id), textColor = sourceColor(id))
            }
        }
        // Only shown when the catalog has more than one brand: a single one is no choice.
        if (ui.families.size > 1) PanelChoices(stringResource(R.string.ports_filter_device)) {
            ui.families.forEach { id ->
                val on = id in filters.families
                FilterPill(stringResource(brandName(id)), on, { onChange(filters.copy(families = if (on) filters.families - id else filters.families + id)) }, accent = brandColor(id), textColor = brandColor(id))
            }
        }
        PanelChoices(stringResource(R.string.ports_filter_category)) {
            ui.categories.forEach { id ->
                val on = id in filters.categories
                FilterPill(stringResource(categoryName(id)), on, {
                    onChange(filters.copy(categories = if (on) filters.categories - id else filters.categories + id))
                }, accent = PortColors.Source)
            }
        }
        SwitchRow(stringResource(R.string.ports_filter_verified), filters.onlyVerified, { onChange(filters.copy(onlyVerified = it)) })
        SwitchRow(stringResource(R.string.ports_filter_owned), filters.onlyOwned, { onChange(filters.copy(onlyOwned = it)) })
        SwitchRow(stringResource(R.string.ports_filter_ready), filters.onlyReady, { onChange(filters.copy(onlyReady = it)) })
        SwitchRow(stringResource(R.string.ports_filter_installed), filters.onlyInstalled, { onChange(filters.copy(onlyInstalled = it)) })
    }
}
