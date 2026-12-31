package app.gameport.feature.game

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.StageTabs
import app.gameport.core.designsystem.component.etaText
import app.gameport.core.designsystem.component.speedText
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.Stand
import app.gameport.core.designsystem.component.installStatusText
import app.gameport.core.model.ExtraPlanItem
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.stage

/** How many of the extra content still to come are named in the card; the rest are counted. */
private const val EXTRAS_SHOWN = 2

/** The steps an install goes through, with the current one highlighted, what it is doing, and its progress: the same as on the downloads page, in a card of its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstallCard(state: InstallState, speedUnit: SpeedUnit, extras: List<ExtraPlanItem>, onCancel: (() -> Unit)?, onPause: (() -> Unit)? = null, onReopen: (() -> Unit)? = null) {
    val stage = state.stage ?: return
    // Where each extra content stands: the ones in the game's download are in place when the game is downloaded, the others are fetched one after the other once it is installed.
    val rows = extraStands(extras, stage, (state as? InstallState.ExtraContent)?.index)
    val inPlace = rows.count { it.second == Stand.DONE }
    val pending = rows.filter { it.second != Stand.DONE }
    val shown = pending.take(EXTRAS_SHOWN)
    val gameInPlace = state is InstallState.ExtraContent
    GlassCard(Modifier.fillMaxWidth()) {
        val downloading = state as? InstallState.Downloading
        val extraProgress = (state as? InstallState.ExtraContent)?.progress
        val overall = downloading?.progress ?: (state as? InstallState.Installing)?.takeIf { it.step == InstallStep.COPYING }?.progress ?: extraProgress
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    downloading != null && !downloading.verifying -> stringResource(R.string.game_downloading_title)
                    gameInPlace -> stringResource(R.string.game_extra_title)
                    else -> installStatusText(state, speedUnit).orEmpty()
                },
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (downloading != null && !downloading.verifying && downloading.bytesPerSecond > 0) {
                Text(
                    listOfNotNull(speedText(downloading.bytesPerSecond, speedUnit), downloading.etaSeconds?.let { etaText(it) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        StageTabs(stage)
        // Always one bar under the steps, moving on its own while a step has no measure.
        if (overall != null) LinearProgressIndicator(progress = { overall }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
        // The game, then the extra content: the game is greyed once it is in place.
        ProgressLine(Icons.Filled.FileDownload, stringResource(R.string.install_game), if (gameInPlace) null else overall, if (gameInPlace) Icons.Filled.Check else null, dimmed = gameInPlace)
        shown.forEach { (item, stand) ->
            ProgressLine(
                Icons.Filled.Extension,
                item.name,
                if (stand == Stand.ACTIVE) extraProgress else null,
                note = if (stand != Stand.ACTIVE && item.withGame) stringResource(R.string.install_extra_with_game) else null,
            )
        }
        val more = pending.size - shown.size
        if (inPlace > 0 || more > 0) {
            Text(
                listOfNotNull(
                    if (inPlace > 0) stringResource(R.string.install_extras_in_place, inPlace) else null,
                    if (more > 0) stringResource(R.string.install_extras_more, more) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The confirmation first, only while Android waits for it; the two others stay for the whole install, greyed when they cannot be used in this step.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state is InstallState.Installing && onReopen != null) {
                PillButton(stringResource(R.string.game_reopen_confirmation), Icons.Filled.OpenInNew, onReopen, kind = ButtonKind.PRIMARY)
            }
            PillButton(stringResource(R.string.game_pause), Icons.Filled.Pause, { onPause?.invoke() }, enabled = onPause != null)
            PillButton(stringResource(R.string.game_cancel), Icons.Filled.Close, { onCancel?.invoke() }, kind = ButtonKind.DESTRUCTIVE, enabled = onCancel != null)
        }
    }
}

/** One thing being fetched or put in place: its name, then a short bar and its figure at the end of the line. */
@Composable
private fun ProgressLine(icon: ImageVector, name: String, progress: Float?, mark: ImageVector? = null, note: String? = null, dimmed: Boolean = false) {
    Row(Modifier.fillMaxWidth().alpha(if (dimmed) 0.55f else 1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (mark != null) Icon(mark, contentDescription = null, modifier = Modifier.size(16.dp))
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.width(120.dp))
            Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 40.dp))
        }
    }
}
