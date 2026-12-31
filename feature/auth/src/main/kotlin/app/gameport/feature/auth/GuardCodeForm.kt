package app.gameport.feature.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glassTextFieldColors
import app.gameport.core.model.AuthState
import app.gameport.core.model.GuardCodeKind
import app.gameport.core.model.GuardProblem

/** The Steam Guard code, from the Steam mobile app or from an e-mail, depending on the account, and the approval in the mobile app when Steam allows it. */
@Composable
internal fun GuardCodeForm(state: AuthState.AwaitingCode, onSubmit: (String) -> Unit, onAskAgain: () -> Unit, onCancel: () -> Unit) {
    // A new request for a code (the last one was refused) starts from an empty field.
    val code = remember(state.attempt) { GuardCodeField() }
    AuthColumn {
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
                shape = Shapes.Row,
                colors = glassTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            AuthButton(Icons.AutoMirrored.Filled.Login, R.string.auth_submit, { onSubmit(code.text) }, kind = ButtonKind.PRIMARY, enabled = code.ready)
        } else if (state.canApprove) {
            CircularProgressIndicator()
        }
        if (state.canAskEmail) AuthButton(Icons.Filled.Email, R.string.auth_new_email, onAskAgain)
        if (state.canAskApproval) AuthButton(Icons.Filled.PhoneAndroid, R.string.auth_ask_approval, onAskAgain)
        CancelButton(onCancel)
    }
}

/** Shows capitals without touching the text itself. */
private val Capitals = VisualTransformation { TransformedText(AnnotatedString(String(CharArray(it.length) { i -> it[i].uppercaseChar() })), OffsetMapping.Identity) }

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
