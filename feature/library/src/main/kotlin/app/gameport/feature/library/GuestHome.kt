package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import app.gameport.core.designsystem.GamePortLogo
import app.gameport.core.designsystem.GlassButton
import app.gameport.core.designsystem.glass
import app.gameport.core.settings.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.serialization.Serializable

@Serializable
data object GuestHomeRoute

@HiltViewModel
class GuestHomeViewModel @Inject constructor(private val settings: UserSettings) : ViewModel() {
    /** Back to the sign-in: the player wants to use a Steam account after all. */
    fun onSignIn() = settings.setUseWithoutSteam(false)
}

/**
 * What GamePort opens on when the player uses it without a Steam account: the ports this device can run, which need none. The Steam library
 * is not there; signing in is one tap away.
 */
@Composable
fun GuestHomeScreen(onOpenSettings: () -> Unit, viewModel: GuestHomeViewModel = hiltViewModel()) {
    Column(
        // Scrolls, so a small window never cuts it; the margin is the same above and below.
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GamePortLogo(Modifier.size(72.dp))
        Column(
            Modifier.fillMaxWidth().widthIn(max = 720.dp).glass(RoundedCornerShape(18.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.guest_ports_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.guest_ports_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(onClick = viewModel::onSignIn) {
                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.guest_sign_in))
            }
            GlassButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.guest_settings))
            }
        }
    }
}
