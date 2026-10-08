package app.gameport.feature.ports

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** The ports compatible with this device. */
@Serializable
data object PortsRoute

/** What GamePort opens on when the player uses it without a Steam account. */
@Serializable
data object GuestHomeRoute

@Serializable
data class PortRoute(val id: String, val game: String? = null)

fun NavGraphBuilder.portsScreen(onBack: () -> Unit, onOpenPort: (String, String?) -> Unit) {
    composable<PortsRoute> { PortsScreen(onBack = onBack, onOpenPort = onOpenPort) }
}

fun NavGraphBuilder.portScreen(onBack: () -> Unit) {
    composable<PortRoute> { PortScreen(onBack = onBack) }
}

fun NavGraphBuilder.guestHomeScreen(onOpenPort: (String, String?) -> Unit, onOpenSettings: () -> Unit) {
    composable<GuestHomeRoute> { GuestHomeScreen(onOpenPort = onOpenPort, onOpenSettings = onOpenSettings) }
}
