package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PanelGroup
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SidePanel
import app.gameport.core.designsystem.theme.GlassBorder
import app.gameport.core.model.AppKind

/** The filters, in the panel that slides in over the library. The library behind already follows each choice. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterPanel(open: Boolean, filters: LibraryFilters, onChange: (LibraryFilters) -> Unit, onClose: () -> Unit) {
    SidePanel(
        open = open,
        title = stringResource(R.string.filter_title),
        closeLabel = stringResource(R.string.filter_close),
        onClose = onClose,
        buttons = {
            PillButton(stringResource(R.string.filter_reset), Icons.Filled.Refresh, onClick = { onChange(LibraryFilters()) }, modifier = Modifier.weight(1f), enabled = !filters.isDefault)
            PillButton(stringResource(R.string.filter_apply), Icons.Filled.Check, onClick = onClose, modifier = Modifier.weight(1f), kind = ButtonKind.PRIMARY)
        },
    ) {
        Chips(R.string.filter_type) {
            AppKind.entries.forEach { kind -> Chip(stringResource(kindLabel(kind)), selected = kind in filters.kinds) { onChange(filters.toggled(kind)) } }
        }
        Chips(R.string.filter_status) {
            InstallFilter.entries.forEach { install -> Chip(stringResource(installLabel(install)), filters.install == install) { onChange(filters.copy(install = install)) } }
        }
        Chips(R.string.filter_owner) {
            Chip(stringResource(R.string.filter_all), filters.owner == OwnerFilter.ALL) { onChange(filters.copy(owner = OwnerFilter.ALL)) }
            Chip(stringResource(R.string.filter_mine), filters.owner == OwnerFilter.MINE) { onChange(filters.copy(owner = OwnerFilter.MINE)) }
            Chip(stringResource(R.string.filter_family), filters.owner == OwnerFilter.FAMILY) { onChange(filters.copy(owner = OwnerFilter.FAMILY)) }
        }
        Chips(R.string.library_row_favorites) {
            Chip(stringResource(R.string.filter_all), !filters.favoritesOnly) { onChange(filters.copy(favoritesOnly = false)) }
            Chip(stringResource(R.string.filter_favorites), filters.favoritesOnly) { onChange(filters.copy(favoritesOnly = true)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(title: Int, content: @Composable () -> Unit) {
    PanelGroup(stringResource(title)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.White.copy(alpha = 0.06f),
            labelColor = Color.White,
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
            selectedLabelColor = Color.White,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = GlassBorder,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

/** The label of an app kind, shown in the filters and on the covers. */
internal fun kindLabel(kind: AppKind): Int = when (kind) {
    AppKind.GAME -> R.string.library_kind_game
    AppKind.DEMO -> R.string.library_kind_demo
    AppKind.BETA -> R.string.library_kind_beta
}
