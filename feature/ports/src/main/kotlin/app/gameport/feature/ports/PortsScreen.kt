package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.catalog.Compatibility
import app.gameport.core.designsystem.component.BackButton
import app.gameport.core.designsystem.icon.GamePortLogo
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.GlassIconButton
import app.gameport.core.designsystem.component.GlassSearchField

/** The store of ports for this device: a search, filters, and the covers of the ports. */
@Composable
fun PortsScreen(onBack: () -> Unit, onOpenPort: (String, String?) -> Unit, viewModel: PortsViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // In a Scaffold, as the other pages: that is what gives the text the colors of the application.
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            StoreHeader(ui, viewModel, leading = { BackButton(onClick = onBack) }, title = stringResource(R.string.ports_title))
            StoreGrid(ui, onOpenPort)
        }
    }
}

/** What GamePort opens on without a Steam account: the same store, with the sign-in and the settings one tap away. */
@Composable
fun GuestHomeScreen(onOpenPort: (String, String?) -> Unit, onOpenSettings: () -> Unit, viewModel: PortsViewModel = hiltViewModel(), guest: GuestHomeViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            StoreHeader(
                ui, viewModel,
                leading = { GamePortLogo(Modifier.size(40.dp)) },
                title = stringResource(R.string.guest_ports_title),
                trailing = {
                    GlassButton(onClick = guest::onSignIn) {
                        Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.guest_sign_in))
                    }
                    GlassIconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.guest_settings))
                    }
                },
            )
            StoreGrid(ui, onOpenPort)
        }
    }
}

@Composable
private fun StoreHeader(
    ui: PortsUi,
    viewModel: PortsViewModel,
    leading: @Composable () -> Unit,
    title: String,
    trailing: @Composable () -> Unit = {},
) {
    var filtersOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            leading()
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            trailing()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassSearchField(
                value = ui.filters.query,
                onValueChange = viewModel::onQuery,
                placeholder = stringResource(R.string.ports_search_hint),
                modifier = Modifier.weight(1f),
            )
            // The number of filters on the button, so a filter left on is never a mystery.
            Box {
                GlassIconButton(onClick = { filtersOpen = true }) {
                    Icon(Icons.Filled.FilterList, contentDescription = stringResource(R.string.ports_filters))
                }
                val active = ui.filters.activeCount
                if (active > 0) {
                    Text(
                        text = active.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(18.dp)
                            .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                            .wrapContentSize(Alignment.Center),
                    )
                }
            }
        }
        // The platforms the files come from, one tap each: the first thing to know about a port.
        if (ui.platforms.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    GlassChip(
                        stringResource(R.string.ports_all),
                        onClick = { viewModel.onFilters(ui.filters.copy(platforms = emptySet())) },
                        accent = if (ui.filters.platforms.isEmpty()) PortColors.Source else null,
                        contentColor = if (ui.filters.platforms.isEmpty()) PortColors.Source else Color.White,
                    )
                }
                items(ui.platforms) { platform ->
                    val on = platform in ui.filters.platforms
                    GlassChip(
                        platformName(platform),
                        onClick = { viewModel.onTogglePlatform(platform) },
                        accent = if (on) sourceColor(platform) else null,
                        contentColor = sourceColor(platform),
                    )
                }
            }
        }
    }
    if (filtersOpen) FiltersDialog(ui, onChange = viewModel::onFilters, onClose = { filtersOpen = false })
}

@Composable
private fun StoreGrid(ui: PortsUi, onOpenPort: (String, String?) -> Unit) {
    when {
        ui.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        ui.shown.isEmpty() -> Text(
            stringResource(if (ui.total == 0) R.string.ports_empty else R.string.ports_no_match),
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(170.dp),
            // The same margin under the covers as above them.
            contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(ui.shown, key = { it.key }) { item ->
                val id = item.entry.manifest.id
                PortCover(
                    item,
                    installed = id in ui.installed,
                    ready = item.key in ui.ready,
                ) { onOpenPort(id, item.game?.sourceId) }
            }
            if (ui.leftOut > 0) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(R.string.ports_left_out, ui.leftOut), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun CompatibilityChip(compatibility: Compatibility) {
    when (compatibility) {
        Compatibility.VERIFIED -> GlassChip(
            stringResource(R.string.compat_verified), contentColor = PortColors.Verified, accent = PortColors.Verified,
            leading = { Icon(Icons.Filled.Check, contentDescription = null, tint = PortColors.Verified, modifier = Modifier.size(16.dp)) },
        )
        Compatibility.ANNOUNCED -> GlassChip(stringResource(R.string.compat_announced))
        Compatibility.MODEL_NOT_LISTED -> GlassChip(
            stringResource(R.string.compat_model_not_listed), contentColor = PortColors.Warning, accent = PortColors.Warning,
            leading = { Icon(Icons.Filled.Warning, contentDescription = null, tint = PortColors.Warning, modifier = Modifier.size(16.dp)) },
        )
        Compatibility.NOT_FOR_THIS_DEVICE -> Unit
    }
}
