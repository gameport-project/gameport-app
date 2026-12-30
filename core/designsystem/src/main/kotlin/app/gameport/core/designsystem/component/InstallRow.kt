package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Where one line of the card of an install stands: not started, going on, in place, or stopped by a failure. */
enum class Stand { WAITING, ACTIVE, DONE, FAILED }

private val InstallGreen = Color(0xFF4CAF50)

/** One line of the card of an install: the mark of where it stands, its name, and its bar and words when it is going on. */
@Composable
fun InstallRow(name: String, stand: Stand, progress: Float?, status: String?, dimmed: Boolean) {
    // Its name on the first line; when it is going on, its bar and, under the bar, what it is doing in thin letters. Nothing sits at the right, so nothing has to line up.
    val thin = MaterialTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Light)
    Column(Modifier.fillMaxWidth().alpha(if (dimmed) 0.55f else 1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                when (stand) {
                    // Green with a white tick once in place.
                    Stand.DONE -> Box(Modifier.size(20.dp).clip(CircleShape).background(InstallGreen), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    Stand.ACTIVE -> Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    }
                    Stand.FAILED -> Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onError, modifier = Modifier.size(14.dp))
                    }
                    Stand.WAITING -> Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)))
                }
            }
            Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            // Not started: what it is waiting for, right after its name.
            if (stand != Stand.ACTIVE && status != null) Text(status, style = thin, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (stand == Stand.ACTIVE) {
            Column(Modifier.padding(start = 30.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                if (status != null) Text(status, style = thin, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        } else if (stand == Stand.DONE && dimmed) {
            LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth().padding(start = 30.dp))
        }
    }
}
