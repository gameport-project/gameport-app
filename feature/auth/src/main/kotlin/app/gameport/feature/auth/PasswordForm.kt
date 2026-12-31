package app.gameport.feature.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glassTextFieldColors

/** The account name and the password. */
@Composable
internal fun PasswordForm(form: SignInForm, onSubmit: () -> Unit, onBack: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    val ready = form.ready
    AuthColumn {
        OutlinedTextField(
            value = form.name,
            onValueChange = { form.name = it },
            label = { Text(stringResource(R.string.auth_account_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            shape = Shapes.Row,
            colors = glassTextFieldColors(),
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
            shape = Shapes.Row,
            colors = glassTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        AuthHint(stringResource(R.string.auth_password_kept))
        AuthButton(Icons.AutoMirrored.Filled.Login, R.string.auth_submit, onSubmit, kind = ButtonKind.PRIMARY, enabled = ready)
        AuthButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.auth_back, onBack)
    }
}
