package app.gameport.feature.game

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.model.GameFile
import app.gameport.core.sync.GameFilesOffer
import app.gameport.core.sync.GameFilesResult
import app.gameport.core.sync.GameFilesState

/** The step of the report window that adds files of the game: closed at first, open when the project asked for some, each file with a box and its size. */
@Composable
internal fun GameFilesStep(offer: GameFilesOffer, open: Boolean, chosen: Set<String>, onOpen: (Boolean) -> Unit, onChosen: (Set<String>) -> Unit) {
    GlassChip(
        label = stringResource(if (open) R.string.game_files_close else R.string.game_files_open),
        onClick = { onOpen(!open) },
        leading = { Icon(if (open) Icons.Filled.Close else Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
        verticalPadding = 8.dp,
    )
    if (!open) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (offer.wanted.isNotEmpty()) Text(stringResource(R.string.game_files_wanted), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.game_files_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        offer.files.forEach { file ->
            val on = file.path in chosen
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { onChosen(if (on) chosen - file.path else chosen + file.path) }.padding(vertical = 4.dp),
            ) {
                Checkbox(checked = on, onCheckedChange = null)
                Text(stringResource(R.string.game_files_line, file.name, fileSize(file.size)), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** What leaves with the report, just above the button that sends it: how many files of the game and their size, or that they are too large. Nothing when none is chosen. */
@Composable
internal fun GameFilesRecap(files: List<GameFile>, tooLarge: Boolean) {
    if (files.isEmpty()) return
    Text(
        if (tooLarge) stringResource(R.string.game_files_too_large) else stringResource(R.string.game_files_total, files.size, fileSize(files.sumOf(GameFile::size))),
        style = MaterialTheme.typography.bodyMedium,
        color = if (tooLarge) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}

/** Where the files stand once they were sent for: a bar, then how it ended, with a way to try again when that can work. */
@Composable
internal fun GameFilesOutcome(state: GameFilesState, onRetry: (Set<String>) -> Unit) {
    when (state) {
        GameFilesState.Idle -> Unit
        is GameFilesState.Sending -> Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.game_files_sending, (state.fraction * 100).toInt()))
            LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.game_files_keep_open), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is GameFilesState.Done -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (state.result) {
                GameFilesResult.SENT -> GlassChip(stringResource(R.string.game_files_sent))
                GameFilesResult.LATER -> Text(stringResource(R.string.game_files_later), color = MaterialTheme.colorScheme.error)
                GameFilesResult.TOO_LARGE -> Text(stringResource(R.string.game_files_too_large), color = MaterialTheme.colorScheme.error)
                GameFilesResult.FAILED -> Text(stringResource(R.string.game_files_failed), color = MaterialTheme.colorScheme.error)
            }
            if (state.result == GameFilesResult.LATER) OutlinedButton(onClick = { onRetry(state.paths) }) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.game_files_retry))
            }
        }
    }
}

@Composable
private fun fileSize(bytes: Long): String =
    if (bytes < 1_000_000) stringResource(R.string.libraries_size_kb, (bytes / 1000).toInt().coerceAtLeast(1)) else stringResource(R.string.libraries_size_mb, bytes / 1_000_000f)
