package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.SavesProof
import app.gameport.core.model.SavesQuestion

/** The question put before a copy goes whose saves are not known to be on Steam, and what the player can answer. */
class SavesAsk(val question: SavesQuestion? = null, val onGoOn: () -> Unit = {}, val onAskAgain: () -> Unit = {}, val onLeave: () -> Unit = {})

/** Nothing was installed or removed: why, what would be lost, and the ways on. A blocked game can never answer, so going on without its saves is always offered. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavesQuestionCard(ask: SavesAsk, busy: Boolean = false) {
    val question = ask.question ?: return
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = CompatOrange, modifier = Modifier.size(26.dp))
            Text(stringResource(if (question.oldCopy) R.string.game_saves_ask_title_old_copy else R.string.game_saves_ask_title), style = MaterialTheme.typography.titleMedium)
        }
        val why = when (question.proof) {
            SavesProof.OFFLINE -> R.string.game_saves_ask_offline
            SavesProof.NO_ANSWER -> R.string.game_saves_ask_no_answer
            SavesProof.NOT_LOOKED -> R.string.game_saves_ask_not_looked
            SavesProof.NONE_SEEN -> R.string.game_saves_ask_none_seen
            SavesProof.NOT_HELD, SavesProof.HELD -> R.string.game_saves_ask_not_held
        }
        Text(stringResource(why), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(if (question.oldCopy) R.string.game_saves_ask_loss_old_copy else R.string.game_saves_ask_loss), color = CompatOrange)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Answer(Icons.Filled.Refresh, R.string.game_saves_ask_again, !busy, ask.onAskAgain)
            if (question.oldCopy) Answer(Icons.Filled.Delete, R.string.game_saves_ask_remove, !busy, ask.onGoOn)
            else Answer(Icons.Filled.Build, R.string.game_saves_ask_install, !busy, ask.onGoOn)
            Answer(Icons.Filled.Close, R.string.game_saves_ask_leave, !busy, ask.onLeave)
        }
    }
}

/** An older copy the player chose to leave beside the game: nothing is asked again by itself, and this is where it is taken up again. */
@Composable
internal fun KeptCopyCard(onLook: () -> Unit) {
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.gamecompat_kept_copy), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.gamecompat_kept_copy_legend), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Answer(Icons.Filled.Delete, R.string.gamecompat_kept_copy_action, true, onLook)
    }
}

@Composable
private fun Answer(icon: ImageVector, label: Int, enabled: Boolean, onClick: () -> Unit) {
    GlassButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label))
    }
}
