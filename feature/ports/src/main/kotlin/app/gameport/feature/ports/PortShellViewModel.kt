package app.gameport.feature.ports

import androidx.lifecycle.ViewModel
import app.gameport.core.model.AuthState
import app.gameport.core.steam.SteamAuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Whether the app's header stands above the page of a port: it goes with an account, a guest has none and the page brings its own back arrow. */
@HiltViewModel
class PortShellViewModel @Inject constructor(auth: SteamAuthRepository) : ViewModel() {
    val authState: StateFlow<AuthState> = auth.authState
}
