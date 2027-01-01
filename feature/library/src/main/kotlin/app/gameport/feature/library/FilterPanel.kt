package app.gameport.feature.library

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.FilterPill
import app.gameport.core.designsystem.component.PanelChoices
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SidePanel
import app.gameport.core.designsystem.theme.GlassBorder
import app.gameport.core.model.AppKind
import app.gameport.core.designsystem.R as DesignR

/** The filters, in the panel that slides in over the library. The library behind already follows each choice. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterPanel(open: Boolean, count: Int, unreported: Int, filters: LibraryFilters, onChange: (LibraryFilters) -> Unit, onClose: () -> Unit) {
    SidePanel(
        open = open,
        title = stringResource(R.string.filter_title),
        closeLabel = stringResource(R.string.filter_close),
        onClose = onClose,
        buttons = {
            PillButton(stringResource(R.string.filter_reset), Icons.Filled.Refresh, onClick = { onChange(LibraryFilters()) }, modifier = Modifier.weight(1f), enabled = !filters.isDefault, height = BUTTON_HEIGHT)
            PillButton(pluralStringResource(R.plurals.filter_apply_count, count, count), Icons.Filled.Check, onClick = onClose, modifier = Modifier.weight(1f), kind = ButtonKind.PRIMARY, height = BUTTON_HEIGHT)
        },
    ) {
        PanelChoices(stringResource(R.string.filter_type)) {
            AppKind.entries.forEach { kind -> FilterPill(stringResource(kindLabel(kind)), selected = kind in filters.kinds, { onChange(filters.toggled(kind)) }) }
        }
        PanelChoices(stringResource(R.string.filter_status)) {
            InstallFilter.entries.forEach { install -> FilterPill(stringResource(installLabel(install)), filters.install == install, { onChange(filters.copy(install = install)) }) }
        }
        PanelChoices(stringResource(R.string.filter_owner)) {
            FilterPill(stringResource(R.string.filter_all), filters.owner == OwnerFilter.ALL, { onChange(filters.copy(owner = OwnerFilter.ALL)) })
            FilterPill(stringResource(R.string.filter_mine), filters.owner == OwnerFilter.MINE, { onChange(filters.copy(owner = OwnerFilter.MINE)) })
            FilterPill(stringResource(R.string.filter_family), filters.owner == OwnerFilter.FAMILY, { onChange(filters.copy(owner = OwnerFilter.FAMILY)) })
        }
        PanelChoices(stringResource(DesignR.string.compat_filter_title)) {
            CompatFilter.entries.forEach { compat ->
                val label = if (compat == CompatFilter.UNREPORTED) stringResource(compatLabel(compat), unreported) else stringResource(compatLabel(compat))
                FilterPill(label, filters.compat == compat, { onChange(filters.copy(compat = compat)) })
            }
        }
        PanelChoices(stringResource(R.string.library_row_favorites)) {
            FilterPill(stringResource(R.string.filter_all), !filters.favoritesOnly, { onChange(filters.copy(favoritesOnly = false)) })
            FilterPill(stringResource(R.string.filter_favorites), filters.favoritesOnly, { onChange(filters.copy(favoritesOnly = true)) })
        }
    }
}

private val BUTTON_HEIGHT = 36.dp

private fun compatLabel(compat: CompatFilter): Int = when (compat) {
    CompatFilter.ALL -> DesignR.string.compat_filter_all
    CompatFilter.COMPATIBLE -> DesignR.string.compat_filter_yes
    CompatFilter.INCOMPATIBLE -> DesignR.string.compat_filter_no
    CompatFilter.UNREPORTED -> DesignR.string.compat_filter_unreported
}

/** The label of an app kind, shown in the filters and on the covers. */
internal fun kindLabel(kind: AppKind): Int = when (kind) {
    AppKind.GAME -> R.string.library_kind_game
    AppKind.DEMO -> R.string.library_kind_demo
    AppKind.BETA -> R.string.library_kind_beta
}
