package app.gameport.feature.auth

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data object AuthRoute

/** [offerPorts]: whether there is anything to use without an account, which is the ports. */
fun NavGraphBuilder.authScreen(offerPorts: () -> Boolean = { true }) {
    composable<AuthRoute> { AuthScreen(offerPorts = offerPorts()) }
}
