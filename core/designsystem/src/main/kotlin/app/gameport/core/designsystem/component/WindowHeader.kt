package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The top of a window: its title at the left, its cross at the right. */
@Composable
fun WindowHeader(title: String, closeLabel: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        GlassIconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = closeLabel, modifier = Modifier.size(18.dp))
        }
    }
}
