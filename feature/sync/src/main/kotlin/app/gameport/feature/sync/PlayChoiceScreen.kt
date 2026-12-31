package app.gameport.feature.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gameport.core.sync.PlayDecisions
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/**
 * In front of a launching game when Steam says another device plays with the account. Three ways out, side by side (one over the other on a phone), each with what it comes to,
 * as Steam's own client asks: not to start, to stop the other device's game and play here, or to play without the Steam ticket.
 */
@Composable
internal fun PlayChoiceScreen(
    pending: PlayDecisions.Pending,
    onQuit: () -> Unit,
    onKick: () -> Unit,
    onPlay: () -> Unit,
) {
    SyncPage(stringResource(R.string.play_title), pending.gameName, stringResource(R.string.play_explanation, pending.gameName)) {
        val choices: @Composable (Modifier) -> Unit = { modifier ->
            Choice(stringResource(R.string.play_quit), stringResource(R.string.play_quit_detail), Icons.Filled.Close, onQuit, ButtonKind.SECONDARY, modifier)
            Choice(stringResource(R.string.play_kick), stringResource(R.string.play_kick_detail, pending.gameName), Icons.Filled.StopCircle, onKick, ButtonKind.PRIMARY, modifier)
            Choice(stringResource(R.string.play_anyway), stringResource(R.string.play_anyway_detail, pending.gameName), Icons.Filled.PlayArrow, onPlay, ButtonKind.SECONDARY, modifier)
        }
        if (windowSize().compact) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { choices(Modifier.fillMaxWidth()) }
        } else {
            // The three cards have the same height, whatever their text, and their buttons are on the same line at the bottom.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) { choices(Modifier.weight(1f).fillMaxHeight()) }
        }
        Text(stringResource(R.string.play_once), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Choice(title: String, detail: String, icon: ImageVector, onClick: () -> Unit, kind: ButtonKind, modifier: Modifier) {
    Column(
        modifier.glass(Shapes.Card).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        PillButton(stringResource(R.string.play_choose), icon, onClick, Modifier.padding(top = 16.dp), kind = kind, height = 48.dp)
    }
}
