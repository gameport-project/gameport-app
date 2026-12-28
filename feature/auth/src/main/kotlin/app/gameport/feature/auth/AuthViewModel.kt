package app.gameport.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.model.AuthState
import app.gameport.core.model.SignInProblem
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

    /** Here rather than in the screen, or its saved state: turning the window keeps it, and nothing of it is written down. */
    val form = SignInForm()

    init {
        viewModelScope.launch {
            repository.authState.collect { state ->
                // Kept after another failure, so that it does not have to be typed again.
                if (state is AuthState.SignedIn || (state is AuthState.Failed && state.problem == SignInProblem.TOO_MANY_ATTEMPTS)) form.forgetPassword()
            }
        }
    }

    fun onSignInClicked() {
        form.forgetPassword()
        viewModelScope.launch { repository.beginQrSignIn() }
    }

    fun onPasswordSignIn() {
        val name = form.name
        val password = form.password
        viewModelScope.launch { repository.beginCredentialsSignIn(name, password) }
    }

    fun onGuardCode(code: String) {
        repository.submitGuardCode(code)
    }

    fun onNewEmailClicked() {
        repository.requestGuardEmail()
    }

    fun onRetryClicked() {
        repository.resetSignIn()
    }

    /** Signing in is optional: the player goes on without a Steam account and can sign in later. */
    fun onContinueWithoutAccount() {
        settings.setUseWithoutSteam(true)
    }

    fun onCancelClicked() {
        form.forgetPassword()
        repository.cancelSignIn()
    }

    override fun onCleared() = form.forgetPassword()
}
