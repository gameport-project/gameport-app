package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortFilters
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.DangerTextButton
import app.gameport.core.designsystem.component.GlassChip

/** The filters of the store: where the files come from, the kind of port, and two switches. The list behind follows each choice. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FiltersDialog(ui: PortsUi, onChange: (PortFilters) -> Unit, onClose: () -> Unit) {
    val filters = ui.filters
    BackdropDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.ports_filters_title)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Section(stringResource(R.string.ports_filter_source)) {
                    ui.platforms.forEach { id ->
                        val on = id in filters.platforms
                        GlassChip(
                            platformName(id),
                            onClick = { onChange(filters.copy(platforms = if (on) filters.platforms - id else filters.platforms + id)) },
                            accent = if (on) sourceColor(id) else null,
                            contentColor = sourceColor(id),
                        )
                    }
                }
                // Only shown when the catalog has more than one brand: a single one is no choice.
                if (ui.families.size > 1) Section(stringResource(R.string.ports_filter_device)) {
                    ui.families.forEach { id ->
                        val on = id in filters.families
                        GlassChip(
                            stringResource(brandName(id)),
                            onClick = { onChange(filters.copy(families = if (on) filters.families - id else filters.families + id)) },
                            accent = if (on) brandColor(id) else null,
                            contentColor = brandColor(id),
                        )
                    }
                }
                Section(stringResource(R.string.ports_filter_category)) {
                    ui.categories.forEach { id ->
                        val on = id in filters.categories
                        GlassChip(
                            stringResource(categoryName(id)),
                            onClick = { onChange(filters.copy(categories = if (on) filters.categories - id else filters.categories + id)) },
                            accent = if (on) PortColors.Source else null,
                            contentColor = if (on) PortColors.Source else Color.White,
                        )
                    }
                }
                SwitchRow(stringResource(R.string.ports_filter_verified), filters.onlyVerified) { onChange(filters.copy(onlyVerified = it)) }
                SwitchRow(stringResource(R.string.ports_filter_owned), filters.onlyOwned) { onChange(filters.copy(onlyOwned = it)) }
                SwitchRow(stringResource(R.string.ports_filter_ready), filters.onlyReady) { onChange(filters.copy(onlyReady = it)) }
                SwitchRow(stringResource(R.string.ports_filter_installed), filters.onlyInstalled) { onChange(filters.copy(onlyInstalled = it)) }
            }
        },
        confirmButton = { Button(onClick = onClose) { Text(stringResource(R.string.ports_filters_done)) } },
        dismissButton = {
            if (filters.activeCount > 0) {
                DangerTextButton(onClick = { onChange(PortFilters()) }) { Text(stringResource(R.string.ports_filters_clear)) }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
