package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes

/** One step of an install. */
data class Step(val label: String, val icon: ImageVector)

/**
 * The steps of an install as tabs sharing the width: the current one filled (red with a cross when it [failed]), the earlier ones ticked in green, the next ones faded.
 */
@Composable
fun StepTabs(steps: List<Step>, current: Int, modifier: Modifier = Modifier, failed: Boolean = false) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
    // Too narrow for every name: only the current step says its own, the others keep their mark.
    val narrow = maxWidth < NAMES_FROM * steps.size
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { index, step ->
            val here = index == current
            val done = index < current
            val fill = when {
                here && failed -> DangerRed
                here -> MaterialTheme.colorScheme.primary
                done -> OkGreen.copy(alpha = 0.14f)
                else -> Color.White.copy(alpha = 0.07f)
            }
            val ink = when {
                here && failed -> Color.White
                here -> MaterialTheme.colorScheme.onPrimary
                done -> OkGreen
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val icon = when {
                here && failed -> Icons.Filled.Close
                done -> Icons.Filled.Check
                else -> step.icon
            }
            Box(Modifier.weight(if (narrow && here) 3f else 1f).heightIn(min = 34.dp).clip(Shapes.Pill).background(fill).padding(horizontal = 6.dp), Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = step.label.takeIf { narrow && !here }, tint = ink, modifier = Modifier.size(15.dp))
                    if (!narrow || here) {
                    Spacer(Modifier.width(6.dp))
                    Text(step.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    }
}

private val NAMES_FROM = 96.dp
