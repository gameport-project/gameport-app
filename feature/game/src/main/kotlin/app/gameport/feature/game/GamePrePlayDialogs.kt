package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.InkOnLight
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.GameNotice
import app.gameport.core.model.pick

/** The messages of the game the player has not been told yet, before it starts. */
@Composable
internal fun NoticesDialog(notices: List<GameNotice>, onUnderstood: () -> Unit, onDismiss: () -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    // One message is the header of the window; several are one block each, so the player reads every one before playing.
    val single = notices.singleOrNull()
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = single?.let { n -> @Composable { NoticeHeader(n, language) } },
        text = {
            if (single != null) {
                Text(single.text.pick(language).replaceFirstChar { it.uppercase() })
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    notices.forEach { notice ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NoticeHeader(notice, language)
                            Text(notice.text.pick(language).replaceFirstChar { it.uppercase() })
                        }
                    }
                }
            }
        },
        confirmButton = {
            // Orange as soon as one of the messages is a warning, the accent of the app when they are all information.
            val allInfo = notices.all { it.isInfo }
            Button(
                onClick = onUnderstood,
                modifier = Modifier.focusRing(Shapes.Pill),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (allInfo) MaterialTheme.colorScheme.primary else CompatOrange,
                    contentColor = if (allInfo) MaterialTheme.colorScheme.onPrimary else InkOnLight,
                ),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.game_warning_understood))
            }
        },
        dismissButton = { PillButton(stringResource(R.string.game_settings_cancel), Icons.Filled.Close, onDismiss) },
    )
}

/** The title of a message in its colour: orange with a warning sign, the accent of the app with an information sign. */
@Composable
private fun NoticeHeader(notice: GameNotice, language: String) {
    val tint: Color = if (notice.isInfo) MaterialTheme.colorScheme.primary else CompatOrange
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (notice.isInfo) Icons.Filled.Info else Icons.Filled.Warning, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
        Text(notice.title.pick(language), color = tint, fontWeight = FontWeight.Bold)
    }
}

/** The access to all files is asked for, never required: the player can always start the game as it is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageAccessDialog(onPlayAnyway: () -> Unit, onOpen: () -> Unit, onDismiss: () -> Unit) {
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_storage_title)) },
        text = { Text(stringResource(R.string.game_storage_text)) },
        // The three answers wrap on a narrow window instead of being cut.
        confirmButton = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(R.string.game_storage_later), Icons.Filled.Close, onDismiss)
                PillButton(stringResource(R.string.game_play_anyway), Icons.Filled.PlayArrow, onPlayAnyway)
                PillButton(stringResource(R.string.game_storage_open), Icons.Filled.Settings, onOpen)
            }
        },
    )
}
