@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.gameport.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.icon.GamePortLogo
import app.gameport.core.model.AuthState
import app.gameport.core.model.SignInProblem

@Composable
fun AuthScreen(offerPorts: Boolean = true, viewModel: AuthViewModel = hiltViewModel()) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    AuthContent(
        authState = authState,
        form = viewModel.form,
        details = { SignInDetails() },
        onSignInClicked = viewModel::onSignInClicked,
        onPasswordSignIn = viewModel::onPasswordSignIn,
        onGuardCode = viewModel::onGuardCode,
        onAskAgainClicked = viewModel::onAskAgainClicked,
        onRetryClicked = viewModel::onRetryClicked,
        onCancelClicked = viewModel::onCancelClicked,
        onContinueWithoutAccount = if (offerPorts) viewModel::onContinueWithoutAccount else null,
    )
}

@Composable
internal fun AuthContent(
    authState: AuthState,
    form: SignInForm,
    details: @Composable () -> Unit,
    onSignInClicked: () -> Unit,
    onPasswordSignIn: () -> Unit,
    onGuardCode: (String) -> Unit,
    onAskAgainClicked: () -> Unit,
    onRetryClicked: () -> Unit,
    onCancelClicked: () -> Unit,
    onContinueWithoutAccount: (() -> Unit)?,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent) {
        // Scrolls, so the keyboard never hides a field; the margin is the same above and below.
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GamePortLogo(Modifier.size(70.dp))
            Text(text = stringResource(R.string.auth_title), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
            when (authState) {
                AuthState.Connecting -> {
                    CircularProgressIndicator()
                    Text(text = stringResource(R.string.auth_connecting))
                }
                AuthState.SigningIn -> {
                    CircularProgressIndicator()
                    Text(text = stringResource(R.string.auth_connecting))
                    CancelButton(onCancelClicked)
                }
                AuthState.SignedOut -> if (form.open) {
                    PasswordForm(form, onSubmit = onPasswordSignIn, onBack = form::close)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AuthButton(Icons.Filled.QrCode2, R.string.auth_sign_in_qr, onSignInClicked, kind = ButtonKind.PRIMARY)
                        AuthButton(Icons.Filled.Key, R.string.auth_sign_in_password, { form.open = true })
                        // Without a port for this device, there is nothing to use without an account.
                        if (onContinueWithoutAccount != null) AuthButton(Icons.AutoMirrored.Filled.ArrowForward, R.string.auth_continue_without, onContinueWithoutAccount)
                    }
                    if (onContinueWithoutAccount != null) AuthHint(stringResource(R.string.auth_without_hint))
                }
                is AuthState.AwaitingConfirmation -> {
                    // On white and rounded, the code is read whatever is behind the page.
                    QrCode(content = authState.challengeUrl, size = 178.dp, modifier = Modifier.clip(Shapes.Card))
                    AuthHint(stringResource(R.string.auth_confirm_in_app))
                    CancelButton(onCancelClicked)
                }
                is AuthState.AwaitingCode -> GuardCodeForm(authState, onGuardCode, onAskAgainClicked, onCancelClicked)
                is AuthState.Failed -> {
                    Text(text = stringResource(R.string.auth_failed))
                    val problem = authState.problem
                    if (problem != null) {
                        Text(text = stringResource(problem.text()), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        if (authState.reason != null || problem == SignInProblem.NO_CONNECTION) SteamAnswer(authState.reason)
                    } else {
                        authState.reason?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
                    }
                    AuthButton(Icons.Filled.Refresh, R.string.auth_retry, onRetryClicked, kind = ButtonKind.PRIMARY)
                }
                is AuthState.SignedIn -> CircularProgressIndicator()
            }
            details()
        }
    }
}

private fun SignInProblem.text(): Int = when (this) {
    SignInProblem.BAD_CREDENTIALS -> R.string.auth_bad_credentials
    SignInProblem.TOO_MANY_ATTEMPTS -> R.string.auth_too_many_attempts
    SignInProblem.NO_CONNECTION -> R.string.auth_no_connection
    SignInProblem.REQUEST_OVER -> R.string.auth_request_over
    SignInProblem.NOT_FINISHED -> R.string.auth_not_finished
    SignInProblem.AGREEMENT -> R.string.auth_agreement
}

/** Steam's own name for what went wrong, small: a picture of the screen is then enough to know it. Null when Steam said nothing, which is worth knowing too. */
@Composable
internal fun SteamAnswer(name: String?) {
    Text(text = stringResource(R.string.auth_steam_answer, name ?: stringResource(R.string.auth_steam_answer_none)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
