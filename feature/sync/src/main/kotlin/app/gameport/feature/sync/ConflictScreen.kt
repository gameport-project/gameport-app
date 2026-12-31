package app.gameport.feature.sync

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.sync.SideSummary
import app.gameport.core.sync.PendingConflict
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.windowSize
import java.util.Date

/** Both versions side by side (one over the other on a phone), with their dates: the player picks which one the game starts with. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConflictScreen(
    conflict: PendingConflict,
    onKeepLocal: () -> Unit,
    onUseCloud: () -> Unit,
    onDecideLater: () -> Unit,
) {
    SyncPage(stringResource(R.string.conflict_title), conflict.gameName, stringResource(R.string.conflict_explanation)) {
        val local: @Composable (Modifier) -> Unit = { Version(stringResource(R.string.conflict_this_headset), conflict.local, it) }
        val cloud: @Composable (Modifier) -> Unit = { Version(stringResource(R.string.conflict_steam_cloud), conflict.cloud, it) }
        if (windowSize().compact) {
            local(Modifier.fillMaxWidth())
            cloud(Modifier.fillMaxWidth())
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                local(Modifier.weight(1f))
                cloud(Modifier.weight(1f))
            }
        }
        Text(stringResource(R.string.conflict_safe), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.conflict_keep_local), Icons.Filled.PhoneAndroid, onKeepLocal, kind = ButtonKind.PRIMARY, height = 48.dp)
            PillButton(stringResource(R.string.conflict_use_cloud), Icons.Filled.CloudDownload, onUseCloud, kind = ButtonKind.PRIMARY, height = 48.dp)
            PillButton(stringResource(R.string.conflict_later), Icons.Filled.Schedule, onDecideLater, height = 48.dp)
        }
    }
}

@Composable
private fun Version(title: String, summary: SideSummary, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    GlassCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.conflict_files, summary.fileCount, Formatter.formatFileSize(context, summary.totalBytes)))
        Text(
            stringResource(
                R.string.conflict_last_change,
                DateFormat.getMediumDateFormat(context).format(Date(summary.newestMillis)) + " " +
                    DateFormat.getTimeFormat(context).format(Date(summary.newestMillis)),
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
