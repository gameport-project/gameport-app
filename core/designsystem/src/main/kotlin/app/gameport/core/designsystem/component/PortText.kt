package app.gameport.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.R
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState

/** The version of the installed app of a port, and the newer one next to it. What is not known is not said. */
@Composable
fun PortVersionText(installed: String?, available: String?) {
    val text = listOfNotNull(
        installed?.let { stringResource(R.string.port_version, it) },
        available?.let { stringResource(R.string.port_version_available, it) },
    ).joinToString(" · ")
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** What went wrong, with the name of the game and what it lacks when they are known. */
@Composable
fun portErrorText(state: PortInstallState.Failed): String {
    val language = java.util.Locale.getDefault().language
    val game = state.game?.inLanguage(language)?.ifEmpty { null }
    val other = state.alsoIn?.inLanguage(language)?.ifEmpty { null }
    return when {
        state.error == PortError.NOT_OWNED && game != null -> stringResource(R.string.port_error_not_owned_named, game)
        state.error == PortError.NO_FILES && game != null -> stringResource(R.string.port_error_no_files_named, game)
        state.error == PortError.GAME_INCOMPLETE && game != null && state.file != null ->
            stringResource(R.string.port_error_incomplete_named, game, state.file.orEmpty()) + if (other != null) " " + stringResource(R.string.port_error_incomplete_also, other) else ""
        else -> stringResource(errorText(state.error))
    }
}

private fun errorText(error: PortError): Int = when (error) {
    PortError.GAME_INCOMPLETE -> R.string.port_error_incomplete
    PortError.TOO_MANY_REQUESTS -> R.string.port_error_too_many
    PortError.NOT_INSTALLABLE -> R.string.port_error_not_installable
    PortError.OFFLINE -> R.string.port_error_offline
    PortError.NO_RELEASE -> R.string.port_error_no_release
    PortError.DOWNLOAD -> R.string.port_error_download
    PortError.UNREADABLE -> R.string.port_error_unreadable
    PortError.CORRUPT -> R.string.port_error_corrupt
    PortError.WRONG_PACKAGE -> R.string.port_error_wrong_package
    PortError.WRONG_SIGNER -> R.string.port_error_wrong_signer
    PortError.INSTALL_REFUSED -> R.string.port_error_refused
    PortError.NOT_CONFIRMED -> R.string.port_error_not_confirmed
    PortError.NOT_SIGNED_IN -> R.string.port_error_not_signed_in
    PortError.NEEDS_STORAGE_ACCESS -> if (app.gameport.core.install.SharedStorageAccess.usesPermission()) R.string.port_error_storage_legacy else R.string.port_error_storage
    PortError.NOT_OWNED -> R.string.port_error_not_owned
    PortError.NO_FILES -> R.string.port_error_no_files
    PortError.NOT_ENOUGH_SPACE -> R.string.port_error_space
    PortError.DATA_FAILED -> R.string.port_error_data
    PortError.MANUAL_NOT_FOUND -> R.string.port_error_manual_not_found
    PortError.MANUAL_INCOMPLETE -> R.string.port_error_manual_incomplete
    PortError.MANUAL_OVERLAP -> R.string.port_error_manual_overlap
    PortError.APP_UPDATING -> R.string.port_error_app_updating
    PortError.UNEXPECTED -> R.string.port_error_unexpected
}
