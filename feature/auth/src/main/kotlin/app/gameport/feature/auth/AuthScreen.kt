package app.gameport.feature.auth

import app.gameport.core.designsystem.component.GlassButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.icon.GamePortLogo
import app.gameport.core.model.AuthState
import app.gameport.core.model.GuardCodeKind
import app.gameport.core.model.GuardProblem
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
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GamePortLogo(Modifier.size(104.dp))
            Text(text = stringResource(R.string.auth_title), style = MaterialTheme.typography.displaySmall)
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
                    GlassButton(onClick = onSignInClicked) {
                        ButtonLabel(Icons.Filled.QrCode2, R.string.auth_sign_in_qr)
                    }
                    GlassButton(onClick = { form.open = true }) {
                        ButtonLabel(Icons.Filled.Key, R.string.auth_sign_in_password)
                    }
                    // Without a port for this device, there is nothing to use without an account.
                    if (onContinueWithoutAccount != null) {
                        GlassButton(onClick = onContinueWithoutAccount) {
                            ButtonLabel(Icons.AutoMirrored.Filled.ArrowForward, R.string.auth_continue_without)
                        }
                        Text(
                            text = stringResource(R.string.auth_without_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                is AuthState.AwaitingConfirmation -> {
                    Text(text = stringResource(R.string.auth_confirm_in_app))
                    QrCode(content = authState.challengeUrl, size = 240.dp)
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
                    GlassButton(onClick = onRetryClicked) { ButtonLabel(Icons.Filled.Refresh, R.string.auth_retry) }
                }
                is AuthState.SignedIn -> CircularProgressIndicator()
            }
            details()
        }
    }
}

@Composable
internal fun ButtonLabel(icon: androidx.compose.ui.graphics.vector.ImageVector, text: Int) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(text = stringResource(text))
}

@Composable
private fun CancelButton(onClick: () -> Unit) {
    GlassButton(onClick = onClick) { ButtonLabel(Icons.Filled.Close, R.string.auth_cancel) }
}

private fun SignInProblem.text(): Int = when (this) {
    SignInProblem.BAD_CREDENTIALS -> R.string.auth_bad_credentials
    SignInProblem.TOO_MANY_ATTEMPTS -> R.string.auth_too_many_attempts
    SignInProblem.NO_CONNECTION -> R.string.auth_no_connection
    SignInProblem.REQUEST_OVER -> R.string.auth_request_over
    SignInProblem.NOT_FINISHED -> R.string.auth_not_finished
    SignInProblem.AGREEMENT -> R.string.auth_agreement
}

private fun GuardProblem.text(kind: GuardCodeKind?): Int = when (this) {
    GuardProblem.WRONG_CODE -> if (kind == GuardCodeKind.EMAIL) R.string.auth_code_wrong_email else R.string.auth_code_wrong_app
    GuardProblem.EXPIRED_CODE -> R.string.auth_code_expired
    GuardProblem.NEW_REQUEST -> if (kind == GuardCodeKind.EMAIL) R.string.auth_code_new_request_email else R.string.auth_code_new_request
    GuardProblem.NO_ANSWER -> R.string.auth_code_no_answer
    GuardProblem.APPROVAL_OVER -> if (kind == null) R.string.auth_approval_over_only else R.string.auth_approval_over
    GuardProblem.APPROVAL_NO_ANSWER -> R.string.auth_approval_no_answer
    GuardProblem.NEW_APPROVAL -> R.string.auth_new_approval
    GuardProblem.RECONNECTING -> R.string.auth_reconnecting
}

/** Steam's own name for what went wrong, small: a picture of the screen is then enough to know it. Null when Steam said nothing, which is worth knowing too. */
@Composable
private fun SteamAnswer(name: String?) {
    Text(text = stringResource(R.string.auth_steam_answer, name ?: stringResource(R.string.auth_steam_answer_none)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The account name and the password. */
@Composable
private fun PasswordForm(form: SignInForm, onSubmit: () -> Unit, onBack: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    val ready = form.ready
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedTextField(
            value = form.name,
            onValueChange = { form.name = it },
            label = { Text(stringResource(R.string.auth_account_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.password,
            onValueChange = { form.password = it },
            label = { Text(stringResource(R.string.auth_password)) },
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (ready) onSubmit() }),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(if (visible) R.string.auth_password_hide else R.string.auth_password_show),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(text = stringResource(R.string.auth_password_kept), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        GlassButton(onClick = onSubmit, enabled = ready) {
            ButtonLabel(Icons.AutoMirrored.Filled.Login, R.string.auth_submit)
        }
        GlassButton(onClick = onBack) { ButtonLabel(Icons.Filled.ArrowBack, R.string.auth_back) }
    }
}

/** The Steam Guard code, from the Steam mobile app or from an e-mail, depending on the account, and the approval in the mobile app when Steam allows it. */
@Composable
private fun GuardCodeForm(state: AuthState.AwaitingCode, onSubmit: (String) -> Unit, onAskAgain: () -> Unit, onCancel: () -> Unit) {
    // A new request for a code (the last one was refused) starts from an empty field.
    val code = remember(state.attempt) { GuardCodeField() }
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.canType) Text(
            text = when {
                state.kind == GuardCodeKind.APP -> stringResource(R.string.auth_code_app)
                state.emailHint.isNullOrBlank() -> stringResource(R.string.auth_code_email_unknown)
                else -> stringResource(R.string.auth_code_email, state.emailHint!!)
            },
            textAlign = TextAlign.Center,
        )
        if (state.canApprove) {
            Text(
                text = stringResource(if (state.kind != null) R.string.auth_approve_too else R.string.auth_approve_only),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
        state.problem?.let {
            Text(text = stringResource(it.text(state.kind)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        if (state.steamAnswer != null || state.problem == GuardProblem.NO_ANSWER || state.problem == GuardProblem.APPROVAL_NO_ANSWER || state.problem == GuardProblem.RECONNECTING) SteamAnswer(state.steamAnswer)
        if (state.canType) {
            OutlinedTextField(
                value = code.text,
                onValueChange = code::onTyped,
                label = { Text(stringResource(R.string.auth_code_label)) },
                singleLine = true,
                visualTransformation = Capitals,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (code.ready) onSubmit(code.text) }),
                modifier = Modifier.fillMaxWidth(),
            )
            GlassButton(onClick = { onSubmit(code.text) }, enabled = code.ready) {
                ButtonLabel(Icons.AutoMirrored.Filled.Login, R.string.auth_submit)
            }
        } else if (state.canApprove) {
            CircularProgressIndicator()
        }
        if (state.canAskEmail) GlassButton(onClick = onAskAgain) { ButtonLabel(Icons.Filled.Email, R.string.auth_new_email) }
        if (state.canAskApproval) GlassButton(onClick = onAskAgain) { ButtonLabel(Icons.Filled.PhoneAndroid, R.string.auth_ask_approval) }
        CancelButton(onCancel)
    }
}

/** Shows capitals without touching the text itself. */
private val Capitals = VisualTransformation { TransformedText(AnnotatedString(String(CharArray(it.length) { i -> it[i].uppercaseChar() })), OffsetMapping.Identity) }
