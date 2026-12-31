package app.gameport.feature.downloads

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.InstallRow
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.Stand
import app.gameport.core.designsystem.component.WorkCard
import app.gameport.core.designsystem.component.installStatusText
import app.gameport.core.designsystem.component.portErrorText
import app.gameport.core.designsystem.component.speedText
import app.gameport.core.install.ExpansionStorageAccess
import app.gameport.core.install.SharedStorageAccess
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep
import app.gameport.core.model.SpeedUnit
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.PortPart
import app.gameport.core.ports.PortStand
import app.gameport.core.ports.portParts
import android.provider.Settings as AndroidSettings

/** What can be done with a port being installed, or whose install stopped. */
internal enum class PortAction { REOPEN_CONFIRMATION, CANCEL, ALLOW_FILES, RETRY, DISCARD }

internal fun portActions(state: PortInstallState): List<PortAction> = when (state) {
    is PortInstallState.Failed -> listOfNotNull(
        PortAction.ALLOW_FILES.takeIf { state.error == PortError.NEEDS_STORAGE_ACCESS },
        // Nothing changes by itself for these: another folder has to be chosen on the page of the port, or the port cannot be installed.
        PortAction.RETRY.takeIf { state.error !in listOf(PortError.NOT_INSTALLABLE, PortError.MANUAL_NOT_FOUND, PortError.MANUAL_OVERLAP) },
        PortAction.DISCARD,
    )
    is PortInstallState.Installing -> when (state.step) {
        InstallStep.AWAITING_CONFIRMATION -> listOf(PortAction.REOPEN_CONFIRMATION, PortAction.CANCEL)
        // Android is installing: it cannot be stopped any more.
        InstallStep.WORKING -> emptyList()
        InstallStep.WAITING_TURN, InstallStep.COPYING -> listOf(PortAction.CANCEL)
    }
    PortInstallState.PlacingData -> emptyList()
    else -> listOf(PortAction.CANCEL)
}

/** A port being installed, as a game is: one line for the port, and under its name the parts it is made of, each with where it stands. */
@Composable
internal fun PortWorkRow(
    port: PortDownload,
    speedUnit: SpeedUnit,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onReopenConfirmation: () -> Unit,
) {
    val state = port.state ?: return
    val context = LocalContext.current
    WorkCard(
        cover = { PortCover(port) },
        info = {
            WorkTitle(portName(port), onOpen)
            if (state is PortInstallState.Failed) Text(portErrorText(state), color = MaterialTheme.colorScheme.error)
        },
        panel = port.plan?.let { plan -> { portParts(plan, state).forEach { PartLine(it, state, speedUnit) } } },
        actions = {
            portActions(state).forEach { action ->
                when (action) {
                    PortAction.REOPEN_CONFIRMATION -> PillButton(stringResource(R.string.downloads_reopen_confirmation), Icons.AutoMirrored.Filled.OpenInNew, onReopenConfirmation)
                    PortAction.CANCEL -> PillButton(stringResource(R.string.downloads_cancel), Icons.Filled.Close, onCancel, kind = ButtonKind.DESTRUCTIVE)
                    PortAction.ALLOW_FILES -> PillButton(
                        stringResource(if (SharedStorageAccess.usesPermission()) R.string.downloads_allow_storage else R.string.downloads_allow_files), Icons.Filled.Settings,
                        {
                            if (SharedStorageAccess.usesPermission()) ExpansionStorageAccess.openSettings(context)
                            else runCatching { context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        },
                    )
                    PortAction.RETRY -> PillButton(stringResource(R.string.downloads_retry), Icons.Filled.Refresh, onRetry)
                    PortAction.DISCARD -> PillButton(stringResource(R.string.downloads_discard), Icons.Filled.Delete, onDismiss, kind = ButtonKind.DESTRUCTIVE)
                }
            }
        },
    )
}

/** One part, with the line the page of a game uses for its extra content. */
@Composable
private fun PartLine(part: PortPart, state: PortInstallState, speedUnit: SpeedUnit) {
    val name = when (part) {
        is PortPart.App -> stringResource(R.string.downloads_part_app)
        is PortPart.Game -> stringResource(R.string.downloads_part_game, part.name.inLanguage(java.util.Locale.getDefault().language).ifEmpty { part.sourceId })
        is PortPart.Placing -> stringResource(R.string.downloads_part_placing)
    }
    val active = part.stand == PortStand.ACTIVE
    InstallRow(
        name = name,
        stand = when (part.stand) {
            PortStand.WAITING -> Stand.WAITING
            PortStand.ACTIVE -> Stand.ACTIVE
            PortStand.DONE -> Stand.DONE
            PortStand.FAILED, PortStand.MISSING -> Stand.FAILED
        },
        progress = if (active) portProgress(state) else null,
        status = when (part.stand) {
            PortStand.ACTIVE -> portStatus(state, speedUnit)
            PortStand.WAITING -> stringResource(R.string.downloads_part_waiting)
            PortStand.DONE -> stringResource(R.string.downloads_part_done)
            PortStand.FAILED -> stringResource(R.string.downloads_part_failed)
            PortStand.MISSING -> stringResource(R.string.downloads_part_missing)
        },
        dimmed = false,
    )
}

/** How far what is going on has got, or null when that is not known. */
internal fun portProgress(state: PortInstallState): Float? = when (state) {
    is PortInstallState.Downloading -> state.progress
    is PortInstallState.FetchingData -> state.progress.takeIf { it >= 0f }
    is PortInstallState.CopyingData -> state.progress
    is PortInstallState.Installing -> state.progress.takeIf { state.step == InstallStep.COPYING }
    else -> null
}

/** What the active part says it is doing. */
@Composable
private fun portStatus(state: PortInstallState, speedUnit: SpeedUnit): String? = when (state) {
    PortInstallState.Resolving -> stringResource(app.gameport.feature.ports.R.string.port_status_resolving)
    is PortInstallState.Downloading -> listOfNotNull(
        installStatusText(InstallState.Downloading(progress = state.progress, bytesPerSecond = state.bytesPerSecond), speedUnit),
        if (state.preRelease) stringResource(app.gameport.feature.ports.R.string.port_pre_release) else null,
    ).joinToString(" · ")
    PortInstallState.Checking -> stringResource(app.gameport.feature.ports.R.string.port_status_checking)
    is PortInstallState.Installing -> installStatusText(InstallState.Installing(state.step, state.progress), speedUnit)
    is PortInstallState.FetchingData ->
        if (state.checking) stringResource(app.gameport.core.designsystem.R.string.install_verifying, (state.progress * 100).toInt())
        else "${(state.progress * 100).toInt()}%" + if (state.bytesPerSecond > 0) " · " + speedText(state.bytesPerSecond, speedUnit) else ""
    is PortInstallState.CopyingData -> "${(state.progress * 100).toInt()}%"
    PortInstallState.PlacingData, is PortInstallState.Failed -> null
}
