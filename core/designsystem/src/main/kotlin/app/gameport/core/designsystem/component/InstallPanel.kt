package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.CompatOrange
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.MessageBlocking
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes

/**
 * One thing being fetched or put in place in an [InstallPanel]: where it [stand]s, its name, a short bar when it has a measure, and a word at the end of the line.
 * [icon] replaces the mark of where it stands.
 */
data class PanelLine(
    val name: String,
    val stand: Stand,
    val progress: Float? = null,
    val status: String? = null,
    val icon: ImageVector? = null,
    val dimmed: Boolean = false,
)

/** The height of the buttons of an [InstallPanel]. */
val PanelButtonHeight = 36.dp

/**
 * The card of an install, the same for a game and for a port: what is going on and, at the right, how fast; the steps; one bar; a line for each thing fetched; then the buttons.
 * A [failed] install is edged in red. [progress] null moves the bar on its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstallPanel(
    title: String,
    steps: @Composable () -> Unit,
    progress: Float?,
    lines: List<PanelLine>,
    modifier: Modifier = Modifier,
    info: String? = null,
    note: String? = null,
    failed: Boolean = false,
    /** Something is asked of the player: the card is outlined in orange. */
    attention: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    GlassCard(modifier.fillMaxWidth().border(1.dp, if (failed) MessageBlocking else if (attention) CompatOrange else Color.White.copy(alpha = 0.6f), Shapes.Card)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            if (info != null) Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        steps()
        val bar = Modifier.fillMaxWidth().height(8.dp).clip(Shapes.Pill)
        when {
            progress == null -> LinearProgressIndicator(bar)
            else -> Box(bar.background(Color.White.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(Shapes.Pill).background(if (failed) MessageBlocking else MaterialTheme.colorScheme.primary))
            }
        }
        lines.forEach { PanelRow(it) }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // The room kept for a finger would space the buttons away from the rest of the card.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
        }
    }
}

@Composable
private fun PanelRow(line: PanelLine) {
    val tint = when (line.stand) {
        Stand.DONE -> OkGreen
        Stand.FAILED -> MessageBlocking
        Stand.WAITING -> MaterialTheme.colorScheme.onSurfaceVariant
        Stand.ACTIVE -> MaterialTheme.colorScheme.onSurface
    }
    val icon = line.icon ?: when (line.stand) {
        Stand.DONE -> Icons.Filled.Check
        Stand.FAILED -> Icons.Filled.Close
        Stand.WAITING -> Icons.Filled.Sync
        Stand.ACTIVE -> Icons.Filled.FileDownload
    }
    val words = if (line.stand == Stand.FAILED || line.stand == Stand.WAITING) tint else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().alpha(if (line.dimmed) 0.55f else 1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(line.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = words, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line.progress != null || line.stand == Stand.WAITING) {
            Box(Modifier.width(120.dp).height(4.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(line.progress ?: 0f).fillMaxHeight().background(if (line.stand == Stand.ACTIVE) MaterialTheme.colorScheme.primary else tint))
            }
        }
        line.status?.let {
            Text(it, Modifier.widthIn(min = 70.dp), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = words, textAlign = TextAlign.End, maxLines = 1)
        }
    }
}
