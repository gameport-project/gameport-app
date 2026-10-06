package app.gameport.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.model.AuthState
import app.gameport.core.steam.SteamAuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val repository: SteamAuthRepository,
    private val settings: app.gameport.core.settings.UserSettings,
) : ViewModel() {
    val authState: StateFlow<AuthState> = repository.authState

    fun onSignInClicked() {
        viewModelScope.launch { repository.beginQrSignIn() }
    }

    fun onPasswordSignIn(accountName: String, password: String) {
        viewModelScope.launch { repository.beginCredentialsSignIn(accountName, password) }
    }

    fun onGuardCode(code: String) {
        repository.submitGuardCode(code)
    }

    fun onRetryClicked() {
        repository.resetSignIn()
    }

    /** Signing in is optional: the player goes on without a Steam account and can sign in later. */
    fun onContinueWithoutAccount() {
        settings.setUseWithoutSteam(true)
    }

    fun onCancelClicked() {
        repository.cancelSignIn()
    }
}
