package app.gameport.feature.ports

import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.ButtonKind
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import app.gameport.core.model.InstallStep
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.speedText
import app.gameport.core.model.SpeedUnit
import app.gameport.core.ports.PortInstallState

/** The steps of the install and what it is doing, as on the page of a game. A port with games from Steam has two more steps. */
@OptIn(ExperimentalLayoutApi::class)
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
    GlassCard(Modifier.fillMaxWidth()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.forEachIndexed { index, label ->
                val color = when {
                    index == stage -> MaterialTheme.colorScheme.primary
                    index < stage -> PortColors.Verified
                    else -> null
                }
                GlassChip(
                    label = (if (index < stage) "✓ " else "${index + 1}. ") + stringResource(label),
                    accent = color,
                    contentColor = if (color == null) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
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
        if (state is PortInstallState.Installing && state.step == InstallStep.AWAITING_CONFIRMATION) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.port_reopen_confirmation), Icons.AutoMirrored.Filled.OpenInNew, onReopenConfirmation, Modifier.focusRing(Shapes.Pill), height = TOUCH)
            if (showCancel) CancelButton(onCancel)
        }
        if (showCancel && state !is PortInstallState.Installing && state !is PortInstallState.PlacingData) CancelButton(onCancel)
    }
}

@Composable
private fun CancelButton(onCancel: () -> Unit) {
    PillButton(stringResource(R.string.port_cancel), Icons.Filled.Close, onCancel, Modifier.focusRing(Shapes.Pill), kind = ButtonKind.DESTRUCTIVE, height = TOUCH)
}

/** How far a download has got, with its [speed] when it is known, then [note] on a line of its own. */
internal fun downloadLines(progress: Float, speed: String?, note: String?): String {
    val line = listOfNotNull("${(progress * 100).toInt()}%", speed).joinToString(" · ")
    return listOfNotNull(line, note).joinToString("\n")
}
