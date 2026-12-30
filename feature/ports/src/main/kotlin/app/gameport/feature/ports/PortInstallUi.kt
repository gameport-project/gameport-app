package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import app.gameport.core.model.InstallStep
import app.gameport.core.designsystem.component.GlassButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.DangerButton
import app.gameport.core.designsystem.component.speedText
import app.gameport.core.model.SpeedUnit
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState

/** The steps of the install and what it is doing, as on the page of a game. A port with games from Steam has two more steps. */
@Composable
fun PortInstallProgress(state: PortInstallState, hasSteamData: Boolean, onCancel: () -> Unit, onReopenConfirmation: () -> Unit, showCancel: Boolean = true) {
    // With games from Steam they come first: the port is installed once they are there.
    val stage = if (hasSteamData) when (state) {
        is PortInstallState.FetchingData -> 0
        PortInstallState.Resolving, is PortInstallState.Downloading -> 1
        PortInstallState.Checking -> 2
        is PortInstallState.Installing -> 3
        else -> 4
    } else when (state) {
        PortInstallState.Resolving, is PortInstallState.Downloading -> 0
        PortInstallState.Checking -> 1
        is PortInstallState.Installing -> 2
        else -> 3
    }
    val steps = if (hasSteamData) {
        listOf(R.string.port_step_games, R.string.port_step_download, R.string.port_step_check, R.string.port_step_install, R.string.port_step_place)
    } else {
        listOf(R.string.port_step_download, R.string.port_step_check, R.string.port_step_install)
    }
    Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            steps.forEachIndexed { index, label ->
                Text(
                    text = (if (index < stage) "✓ " else "${index + 1}. ") + stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        index == stage -> MaterialTheme.colorScheme.primary
                        index < stage -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        val fraction = when (state) {
            is PortInstallState.Downloading -> state.progress
            // The check of the files already there shows how far it has read, as for the games.
            is PortInstallState.FetchingData -> state.progress
            is PortInstallState.CopyingData -> state.progress
            else -> null
        }
        if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
        val speedUnit = SpeedUnit.MEGABYTES_PER_SECOND
        Text(
            when (state) {
                PortInstallState.Resolving -> stringResource(R.string.port_status_resolving)
                is PortInstallState.Downloading -> downloadLines(
                    state.progress, speed = if (state.bytesPerSecond > 0) speedText(state.bytesPerSecond, speedUnit) else null,
                    note = if (state.preRelease) stringResource(R.string.port_pre_release_text) else null,
                )
                PortInstallState.Checking -> stringResource(R.string.port_status_checking)
                is PortInstallState.Installing -> stringResource(R.string.port_status_installing)
                is PortInstallState.FetchingData ->
                    if (state.checking) stringResource(app.gameport.core.designsystem.R.string.install_verifying, (state.progress * 100).toInt())
                    else stringResource(R.string.port_status_fetching, state.source, state.index, state.total) + "\n${(state.progress * 100).toInt()}%" +
                        if (state.bytesPerSecond > 0) " · " + speedText(state.bytesPerSecond, speedUnit) else ""
                is PortInstallState.CopyingData -> stringResource(R.string.port_status_copying) + "\n${(state.progress * 100).toInt()}%"
                else -> stringResource(R.string.port_status_placing)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        // While Android waits for the confirmation: its window can be opened again, and the install can still be given up, as on the downloads page.
        if (state is PortInstallState.Installing && state.step == InstallStep.AWAITING_CONFIRMATION) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(onClick = onReopenConfirmation) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.port_reopen_confirmation), modifier = Modifier.padding(start = 8.dp))
            }
            if (showCancel) DangerButton(onClick = onCancel) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.port_cancel), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (showCancel && state !is PortInstallState.Installing && state !is PortInstallState.PlacingData) DangerButton(onClick = onCancel) { Text(stringResource(R.string.port_cancel)) }
    }
}

/** How far a download has got, with its [speed] when it is known, then [note] on a line of its own. */
internal fun downloadLines(progress: Float, speed: String?, note: String?): String {
    val line = listOfNotNull("${(progress * 100).toInt()}%", speed).joinToString(" · ")
    return listOfNotNull(line, note).joinToString("\n")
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

