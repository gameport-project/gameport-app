package app.gameport.feature.game

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AlertNote
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.NotificationOrange
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.model.SaveDirection
import app.gameport.core.model.SaveFileInfo
import app.gameport.core.model.SaveFileState
import java.text.DateFormat
import java.util.Date

/** Where this device and Steam Cloud stand, in one card of the colour of what it says. */
@Composable
internal fun Summary(inSync: Boolean, empty: Boolean, localSeen: Long, cloudSeen: Long, offline: Boolean) {
    val now = System.currentTimeMillis()
    fun ago(millis: Long) = DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS).toString()
    val state = stringResource(
        when {
            empty -> R.string.saves_empty
            inSync -> R.string.saves_in_sync
            else -> R.string.saves_differ
        },
    )
    val lines = listOfNotNull(
        if (empty) stringResource(R.string.saves_empty_hint) else null,
        if (localSeen > 0) stringResource(R.string.saves_local_seen, ago(localSeen)) else null,
        if (cloudSeen > 0) stringResource(R.string.saves_cloud_seen, ago(cloudSeen)) else null,
    )
    Column(Modifier.tourTarget(TourIds.SAVES_SUMMARY), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AlertNote(
            title = state.takeIf { lines.isNotEmpty() },
            text = if (lines.isEmpty()) state else lines.joinToString("\n"),
            accent = when {
                empty -> KindBlue
                inSync -> OkGreen
                else -> NotificationOrange
            },
        )
        if (offline) NoticeBlock(listOf(NoticeLine(stringResource(R.string.saves_offline), dot = DangerRed)), blocking = true)
    }
}

@Composable
internal fun PendingCard(direction: SaveDirection, onCancel: () -> Unit) {
    val cancel: @Composable () -> Unit = { PillButton(stringResource(R.string.game_settings_cancel), Icons.Filled.Close, onCancel, kind = ButtonKind.DESTRUCTIVE) }
    NoticeBlock(
        listOf(
            NoticeLine(
                stringResource(if (direction == SaveDirection.RESTORE_FROM_CLOUD) R.string.saves_pending_restore else R.string.saves_pending_send),
                dot = NotificationOrange,
                actions = lineActions(buttons = cancel),
            ),
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FileCard(file: SaveFileState, cloudLabel: Int = R.string.saves_side_cloud) {
    GlassCard(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
            val local = file.local
            val cloud = file.cloud
            val label = when {
                file.identical -> R.string.saves_state_identical
                local == null -> R.string.saves_state_cloud_only
                cloud == null -> R.string.saves_state_local_only
                local.modifiedMillis >= cloud.modifiedMillis -> R.string.saves_state_local_newer
                else -> R.string.saves_state_cloud_newer
            }
            if (file.identical) {
                GlassChip(
                    stringResource(label),
                    contentColor = OkGreen,
                    accent = OkGreen,
                    verticalPadding = 1.dp,
                    leading = { Icon(Icons.Filled.Check, contentDescription = null, tint = OkGreen, modifier = Modifier.size(18.dp)) },
                )
            } else {
                GlassChip(
                    stringResource(label),
                    contentColor = NotificationOrange,
                    accent = NotificationOrange,
                    verticalPadding = 1.dp,
                    leading = { Icon(Icons.Filled.Warning, contentDescription = null, tint = NotificationOrange, modifier = Modifier.size(18.dp)) },
                )
            }
        }
        // The same content under other dates: a game rewrites its files at every start, which says nothing about the content. Compared as shown.
        if (file.identical && formatted(file.local) != formatted(file.cloud)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = NotificationOrange, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.saves_identical_detail), color = NotificationOrange, style = MaterialTheme.typography.bodySmall)
            }
        }
        Side(stringResource(R.string.saves_side_local), file.local)
        Side(stringResource(cloudLabel), file.cloud)
    }
}

@Composable
private fun Side(label: String, info: SaveFileInfo?) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.widthIn(min = 110.dp))
        Text(
            if (info == null) stringResource(R.string.saves_missing)
            else "${Formatter.formatFileSize(context, info.size)} · ${formatted(info)}",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun formatted(info: SaveFileInfo?): String =
    info?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it.modifiedMillis)) }.orEmpty()
