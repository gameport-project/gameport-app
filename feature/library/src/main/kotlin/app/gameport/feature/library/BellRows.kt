package app.gameport.feature.library

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.PricePill
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.GlassBorder
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.SteamConnection

private val RowFill = Color.White.copy(alpha = 0.06f)

/** One thing the bell tells that concerns the device or GamePort: a bar in its colour, its icon, the words and, under them, the way to act on it. */
@Composable
internal fun NoticeRow(icon: ImageVector, accent: Color, text: String, action: String, actionIcon: ImageVector, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(Shapes.AlertRow).background(RowFill).border(1.dp, GlassBorder, Shapes.AlertRow)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                PillButton(action, actionIcon, onClick = onAction, height = Dimens.ControlSmall)
            }
        }
    }
}

/** The lines about updates, patches, the connection and the room left on the device. */
@Composable
internal fun BellNotices(
    notices: NoticesUi,
    lowStorageBytes: Long?,
    onOpenStorage: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenSteamSettings: () -> Unit,
    onPatchAll: () -> Unit,
) {
    lowStorageBytes?.let { free ->
        NoticeRow(
            Icons.Outlined.Storage, CompatOrange, stringResource(R.string.alerts_low_storage, Formatter.formatFileSize(LocalContext.current, free)),
            stringResource(R.string.alerts_manage), Icons.Outlined.Storage, onOpenStorage,
        )
    }
    val connection = when (notices.connection) {
        SteamConnection.ONLINE -> null
        SteamConnection.CONNECTING -> app.gameport.core.designsystem.R.string.status_connecting
        SteamConnection.OFFLINE_MODE -> app.gameport.core.designsystem.R.string.status_offline_mode
        SteamConnection.UNREACHABLE -> app.gameport.core.designsystem.R.string.status_offline
    }
    connection?.let {
        val icon = if (notices.connection == SteamConnection.CONNECTING) Icons.Outlined.Sync else Icons.Outlined.CloudOff
        NoticeRow(icon, KindBlue, stringResource(it), stringResource(R.string.alerts_steam_account), Icons.Outlined.Visibility, onOpenSteamSettings)
    }
    notices.appUpdate?.let {
        NoticeRow(Icons.Outlined.FileDownload, OkGreen, stringResource(R.string.library_app_update, it), stringResource(R.string.alerts_view), Icons.Outlined.Visibility, onOpenUpdates)
    }
    if (notices.updates.isNotEmpty()) {
        val label = if (notices.updates.size == 1) stringResource(R.string.library_game_update_one, notices.updates.first())
        else stringResource(R.string.library_game_update_many, notices.updates.size)
        NoticeRow(Icons.Outlined.FileDownload, OkGreen, label, stringResource(R.string.library_downloads), Icons.Outlined.FileDownload, onOpenDownloads)
    }
    if (notices.patchAllVisible) {
        val progress = notices.patchAll.progress
        val label = if (notices.patchAll.running && progress != null) stringResource(R.string.library_patch_all_running, (progress.done + 1).coerceAtMost(progress.total), progress.total)
        else stringResource(R.string.alerts_patches, notices.patchAll.behind)
        val button = if (notices.patchAll.running) stringResource(R.string.alerts_view) else stringResource(R.string.library_patch_all, notices.patchAll.behind)
        NoticeRow(Icons.Filled.Build, CompatOrange, label, button, Icons.Filled.Build, onPatchAll)
    }
}

/** One game of the bell: its picture, its name, why it is told, its price and the way to its page. */
@Composable
internal fun GameAlertRow(item: AlertItem, onOpen: () -> Unit) {
    val why = listOfNotNull(
        stringResource(R.string.alerts_reason_wishlist).takeIf { item.wishlist },
        stringResource(R.string.alerts_reason_library).takeIf { item.library },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().focusRing(Shapes.AlertRow).clip(Shapes.AlertRow).background(if (item.unread) RowFill else Color.Transparent).border(1.dp, GlassBorder, Shapes.AlertRow).clickable(onClick = onOpen).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item.art?.let { GameImage(art = it, contentDescription = null, modifier = Modifier.width(84.dp).height(39.dp).clip(Shapes.Row)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Text(why, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            item.price?.let { PricePill(it, showInitial = true, compact = false) }
            GlassChip(stringResource(R.string.alerts_android_now), leading = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(12.dp)) }, textStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), verticalPadding = 2.dp, horizontalPadding = 6.dp)
        }
        PillButton(stringResource(R.string.alerts_view), null, onClick = onOpen, kind = ButtonKind.PRIMARY, height = Dimens.ControlSmall)
    }
}
