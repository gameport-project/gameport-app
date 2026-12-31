package app.gameport.feature.game

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget

/** The facts about the game in one strip: how big it is, how long it was played (here, and on the Steam account once Steam answered), its version, then what the last run measured. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameFacts(content: GameUiState.Content, flags: GameFlags, lastRun: LastRun?, installedVersion: String?) {
    val context = LocalContext.current
    val build = content.game.androidBuild
    val none = stringResource(R.string.game_info_unknown)
    GlassCard(Modifier.fillMaxWidth().tourTarget(TourIds.GAME_INFO), PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Fact(stringResource(R.string.game_info_download), build?.downloadBytes?.let { Formatter.formatFileSize(context, it) } ?: none)
            Fact(stringResource(R.string.game_info_installed), build?.installBytes?.let { Formatter.formatFileSize(context, it) } ?: none)
            if (flags.installed) {
                Fact(stringResource(R.string.game_info_played_device), durationText((content.playtime.deviceMillis / 60_000L).toInt()))
                content.playtime.steamMinutes?.let { Fact(stringResource(R.string.game_info_played_steam), durationText(it)) }
            }
            installedVersion?.let { Fact(stringResource(R.string.game_info_version), it) }
        }
        lastRun?.let { LastRunFacts(it) }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

/** A memory in megabytes of 1024 kilobytes, as the log of the game counts it (the system's own formatter counts in thousands), in gigabytes from a thousand of them. */
@Composable
internal fun megabytes(value: Int): String =
    if (value >= 1000) stringResource(R.string.game_run_gb, value / 1024.0) else stringResource(R.string.game_run_mb, value)

@Composable
internal fun durationText(minutes: Int): String = when {
    minutes <= 0 -> stringResource(R.string.game_duration_none)
    minutes < 60 -> stringResource(R.string.game_duration_minutes, minutes)
    else -> stringResource(R.string.game_duration_hours, minutes / 60, minutes % 60)
}
