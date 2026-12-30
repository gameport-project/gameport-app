@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.gameport.feature.downloads

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.DangerButton
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.InstallRow
import app.gameport.core.designsystem.component.Stand
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.designsystem.component.installStatusText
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
import app.gameport.core.designsystem.component.portErrorText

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
    val manifest = port.manifest
    val language = java.util.Locale.getDefault().language
    BoxWithConstraints(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(12.dp)) {
        val compact = maxWidth < 600.dp
        val cover: @Composable () -> Unit = {
            Box(Modifier.width(54.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp))) {
                val game = port.game
                if (game != null) {
                    GameImage(
                        app.gameport.core.model.Art(app.gameport.core.model.SteamImages.asset(game.appId, "library_600x900.jpg"), listOfNotNull(app.gameport.core.model.SteamImages.asset(game.appId, "header.jpg"))), null, Modifier.fillMaxSize(),
                    )
                } else manifest.media.cover?.let { GameImage(app.gameport.core.model.Art(it.url), null, Modifier.fillMaxSize()) }
            }
        }
        val info: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    port.game?.name?.inLanguage(language)?.ifEmpty { null } ?: manifest.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen),
                )
                port.plan?.let { plan -> portParts(plan, state).forEach { PartLine(it, state, speedUnit) } }
                if (state is PortInstallState.Failed) Text(portErrorText(state), color = MaterialTheme.colorScheme.error)
            }
        }
        val actions: @Composable () -> Unit = {
            portActions(state).forEach { action ->
                when (action) {
                    PortAction.REOPEN_CONFIRMATION -> GlassButton(onClick = onReopenConfirmation) { Label(Icons.AutoMirrored.Filled.OpenInNew, R.string.downloads_reopen_confirmation) }
                    PortAction.CANCEL -> DangerButton(onClick = onCancel) { Label(Icons.Filled.Close, R.string.downloads_cancel) }
                    PortAction.ALLOW_FILES -> GlassButton(onClick = {
                        if (SharedStorageAccess.usesPermission()) ExpansionStorageAccess.openSettings(context)
                        else runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Label(Icons.Filled.SettingsIcon, if (SharedStorageAccess.usesPermission()) R.string.downloads_allow_storage else R.string.downloads_allow_files) }
                    PortAction.RETRY -> GlassButton(onClick = onRetry) { Label(Icons.Filled.Refresh, R.string.downloads_retry) }
                    PortAction.DISCARD -> DangerButton(onClick = onDismiss) { Label(Icons.Filled.Delete, R.string.downloads_discard) }
                }
            }
        }
        if (compact) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                    cover()
                    info(Modifier.weight(1f))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                cover()
                info(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
            }
        }
    }
}

@Composable
private fun Label(icon: ImageVector, text: Int) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(stringResource(text))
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
