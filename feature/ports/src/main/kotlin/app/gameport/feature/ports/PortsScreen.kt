package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.icon.GamePortLogo
import app.gameport.core.designsystem.theme.Shapes

/**
 * The store of ports for this device: a search, filters, and the covers of the ports. The section is left by the navigation of the header,
 * so [onBack] has no arrow of its own here.
 */
@Composable
fun PortsScreen(@Suppress("UNUSED_PARAMETER") onBack: () -> Unit, onOpenPort: (String, String?) -> Unit, viewModel: PortsViewModel = hiltViewModel()) {
    PortsContent(viewModel, onOpenPort)
}

/** What GamePort opens on without a Steam account: the same store, with the sign-in and the settings one tap away. */
@Composable
fun GuestHomeScreen(onOpenPort: (String, String?) -> Unit, onOpenSettings: () -> Unit, viewModel: PortsViewModel = hiltViewModel(), guest: GuestHomeViewModel = hiltViewModel()) {
    PortsContent(viewModel, onOpenPort) { GuestTitle(guest::onSignIn, onOpenSettings) }
}

/** The list, with [title] above the search where the app's header is not shown. The filters open over it. */
@Composable
private fun PortsContent(viewModel: PortsViewModel, onOpenPort: (String, String?) -> Unit, title: (@Composable () -> Unit)? = null) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        // In a Scaffold, as the other pages: that is what gives the text the colors of the application.
        Scaffold { padding ->
            PortsGrid(ui, onOpenPort, padding) {
                PortsHeader(ui, viewModel::onQuery, viewModel::onFilters, viewModel::onTogglePlatform, onFilters = { filtersOpen = true }, title)
            }
        }
        FiltersPanel(filtersOpen, ui, onChange = viewModel::onFilters, onClose = { filtersOpen = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuestTitle(onSignIn: () -> Unit, onOpenSettings: () -> Unit) {
    // The buttons go under the title when the window has no room beside it.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GamePortLogo(Modifier.size(40.dp))
            Text(stringResource(R.string.guest_ports_title), style = MaterialTheme.typography.headlineSmall)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.guest_sign_in), Icons.Filled.Key, onSignIn, Modifier.focusRing(Shapes.Pill), kind = ButtonKind.PRIMARY, height = TOUCH)
            PillButton(stringResource(R.string.guest_settings), Icons.Filled.Settings, onOpenSettings, Modifier.focusRing(Shapes.Pill), height = TOUCH)
        }
    }
}

/** The smallest a touch target of these pages is. */
internal val TOUCH = 48.dp
