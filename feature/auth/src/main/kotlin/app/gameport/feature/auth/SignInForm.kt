package app.gameport.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.gameport.core.model.STEAM_GUARD_CODE_LENGTH
import app.gameport.core.model.steamGuardCode

/** The account name and the password being typed. In memory only. */
class SignInForm {
    var open by mutableStateOf(false)
    var name by mutableStateOf("")
    var password by mutableStateOf("")

    val ready: Boolean get() = name.isNotBlank() && password.isNotEmpty()

    fun forgetPassword() {
        password = ""
    }

    fun close() {
        open = false
        forgetPassword()
    }
}

/**
 * The field of the Steam Guard code. The text is left as the keyboard wrote it: changing it at each letter makes keyboards that still hold the word write its start again. It is put in the
 * form Steam expects when it is sent.
 */
internal class GuardCodeField {
    var text by mutableStateOf("")
        private set

    val ready: Boolean get() = steamGuardCode(text).length >= STEAM_GUARD_CODE_LENGTH

    fun onTyped(typed: String) {
        text = typed
    }
}
