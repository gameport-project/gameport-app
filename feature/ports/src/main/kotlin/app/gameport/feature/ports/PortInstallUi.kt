package app.gameport.feature.ports

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.InstallPanel
import app.gameport.core.designsystem.component.PanelButtonHeight
import app.gameport.core.designsystem.component.PanelLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.Stand
import app.gameport.core.designsystem.component.Step
import app.gameport.core.designsystem.component.StepTabs
import app.gameport.core.designsystem.component.speedText
import app.gameport.core.model.InstallStep
import app.gameport.core.model.SpeedUnit
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState
import java.util.Locale

/** The steps of an install of a port. With games from Steam they come first: the port is installed once they are there, and they are put in place last. */
private enum class PortStage { GAMES, DOWNLOAD, CHECK, INSTALL, PLACE }

/** The step a failure belongs to, or null when the install never started. */
private fun failedAt(error: PortError): PortStage? = when (error) {
    PortError.OFFLINE, PortError.NO_RELEASE, PortError.DOWNLOAD, PortError.TOO_MANY_REQUESTS -> PortStage.DOWNLOAD
    PortError.CORRUPT, PortError.WRONG_PACKAGE, PortError.WRONG_SIGNER, PortError.UNREADABLE -> PortStage.CHECK
    PortError.INSTALL_REFUSED, PortError.NOT_CONFIRMED -> PortStage.INSTALL
    PortError.NOT_OWNED, PortError.NO_FILES, PortError.DATA_FAILED, PortError.GAME_INCOMPLETE -> PortStage.GAMES
    else -> null
}

internal fun failedStage(error: PortError): Any? = failedAt(error)

private fun stageOf(state: PortInstallState): PortStage = when (state) {
    is PortInstallState.FetchingData -> PortStage.GAMES
    PortInstallState.Resolving, is PortInstallState.Downloading -> PortStage.DOWNLOAD
    PortInstallState.Checking -> PortStage.CHECK
    is PortInstallState.Installing -> PortStage.INSTALL
    is PortInstallState.Failed -> failedAt(state.error) ?: PortStage.DOWNLOAD
    else -> PortStage.PLACE
}

/** The card of the install of a port, the same as that of a game: the steps, what it is doing, the port and its games, and what can be done about it. */
@Composable
internal fun PortInstallProgress(state: PortInstallState, ui: PortUi, entry: PortEntry, actions: PortPageActions) {
    val language = Locale.getDefault().language
    val steam = entry.manifest.data?.sources.orEmpty().filter { it.type == "steam" }
    val hasGames = steam.isNotEmpty()
    val order = if (hasGames) PortStage.entries else listOf(PortStage.DOWNLOAD, PortStage.CHECK, PortStage.INSTALL)
    val stage = stageOf(state)
    val current = order.indexOf(stage).let { if (it < 0) order.lastIndex else it }
    val failed = state is PortInstallState.Failed
    val steps = order.map {
        when (it) {
            PortStage.GAMES -> Step(stringResource(R.string.port_step_games), Icons.Outlined.Cloud)
            PortStage.DOWNLOAD -> Step(stringResource(R.string.port_step_download), Icons.Outlined.Power)
            PortStage.CHECK -> Step(stringResource(R.string.port_step_check), Icons.Outlined.VerifiedUser)
            PortStage.INSTALL -> Step(stringResource(R.string.port_step_install), Icons.Outlined.InstallMobile)
            PortStage.PLACE -> Step(stringResource(R.string.port_step_place), Icons.Outlined.Folder)
        }
    }
    val progress = when (state) {
        is PortInstallState.Downloading -> state.progress
        // The check of the files already there shows how far it has read, as for the games.
        is PortInstallState.FetchingData -> state.progress
        is PortInstallState.CopyingData -> state.progress
        is PortInstallState.Failed -> (current + 1f) / order.size
        else -> null
    }
    val speed = when (state) {
        is PortInstallState.Downloading -> state.bytesPerSecond
        is PortInstallState.FetchingData -> state.bytesPerSecond
        else -> 0L
    }
    val percent = progress?.let { "${(it * 100).toInt()}%" }

    // The port, then the games it needs.
    val portDone = !failed && stage > PortStage.INSTALL
    val portLine = PanelLine(
        stringResource(R.string.port_line, entry.manifest.name),
        stand = when {
            failed && stage != PortStage.GAMES -> Stand.FAILED
            portDone -> Stand.DONE
            !failed && stage > PortStage.GAMES -> Stand.ACTIVE
            else -> Stand.WAITING
        },
        progress = when {
            failed && stage != PortStage.GAMES -> 1f
            portDone -> 1f
            state is PortInstallState.Downloading -> state.progress
            else -> null
        },
        status = when {
            failed && stage == PortStage.CHECK -> stringResource(R.string.port_line_rejected)
            failed && stage != PortStage.GAMES -> stringResource(R.string.port_line_failed)
            portDone -> stringResource(R.string.port_line_done)
            state is PortInstallState.Downloading -> percent
            stage == PortStage.GAMES -> stringResource(R.string.port_line_waiting)
            else -> null
        },
    )
    val fetching = state as? PortInstallState.FetchingData
    val gameLines = steam.filter { it.id in ui.needed || it.id == fetching?.sourceId }.map { source ->
        val here = source.id == fetching?.sourceId
        val done = !here && source.id in ui.present
        PanelLine(
            source.label.inLanguage(language).ifEmpty { source.id },
            stand = when {
                failed && stage == PortStage.GAMES -> Stand.FAILED
                done -> Stand.DONE
                here -> Stand.ACTIVE
                else -> Stand.WAITING
            },
            progress = if (here) fetching?.progress else if (done) 1f else null,
            status = when {
                failed && stage == PortStage.GAMES -> stringResource(R.string.port_line_failed)
                done -> stringResource(R.string.port_line_done)
                here -> percent
                else -> stringResource(R.string.port_line_waiting)
            },
        )
    }
    InstallPanel(
        title = when (state) {
            PortInstallState.Resolving -> stringResource(R.string.port_status_resolving)
            is PortInstallState.Downloading -> stringResource(R.string.port_status_downloading)
            PortInstallState.Checking -> stringResource(R.string.port_status_checking)
            is PortInstallState.Installing -> stringResource(R.string.port_status_installing)
            is PortInstallState.FetchingData ->
                if (state.checking) stringResource(app.gameport.core.designsystem.R.string.install_verifying, (state.progress * 100).toInt())
                else stringResource(R.string.port_status_fetching, state.source, state.index, state.total)
            is PortInstallState.CopyingData -> stringResource(R.string.port_status_copying)
            is PortInstallState.Failed -> stringResource(R.string.port_error_title)
            else -> stringResource(R.string.port_status_placing)
        },
        info = if (progress != null && !failed) downloadLines(progress, if (speed > 0) speedText(speed, SpeedUnit.MEGABYTES_PER_SECOND) else null, null) else null,
        note = if (state is PortInstallState.Downloading && state.preRelease) stringResource(R.string.port_pre_release_text) else null,
        steps = { StepTabs(steps, current, failed = failed) },
        progress = progress,
        failed = failed,
        lines = listOf(portLine) + gameLines,
    ) {
        if (failed) {
            PillButton(stringResource(R.string.port_retry), Icons.Filled.Refresh, actions.onRetry, kind = ButtonKind.PRIMARY, height = PanelButtonHeight)
            PillButton(stringResource(R.string.port_cancel), Icons.Filled.Close, actions.onDismissError, kind = ButtonKind.DESTRUCTIVE, height = PanelButtonHeight)
        } else {
            // While Android waits for the confirmation: its window can be opened again, and the install can still be given up, as on the downloads page.
            val confirming = state is PortInstallState.Installing && state.step == InstallStep.AWAITING_CONFIRMATION
            if (confirming) PillButton(stringResource(R.string.port_reopen_confirmation), Icons.AutoMirrored.Filled.OpenInNew, actions.onReopenConfirmation, height = PanelButtonHeight)
            if (confirming || (state !is PortInstallState.Installing && state !is PortInstallState.PlacingData)) {
                PillButton(stringResource(R.string.port_cancel), Icons.Filled.Close, actions.onCancel, kind = ButtonKind.DESTRUCTIVE, height = PanelButtonHeight)
            }
        }
    }
}

/** How far a download has got, with its [speed] when it is known, then [note] on a line of its own. */
internal fun downloadLines(progress: Float, speed: String?, note: String?): String {
    val line = listOfNotNull("${(progress * 100).toInt()}%", speed).joinToString(" · ")
    return listOfNotNull(line, note).joinToString("\n")
}
