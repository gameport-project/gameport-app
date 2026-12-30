package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.glass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.model.Reached

/** The words of an answer to "how far did the game get?". */
@Composable
fun reachedLabel(reached: Reached): String = stringResource(
    when (reached) {
        Reached.NEVER_STARTED -> R.string.reached_never_started
        Reached.MENU -> R.string.reached_menu
        Reached.IN_GAME -> R.string.reached_in_game
        Reached.OFFLINE_ONLY -> R.string.reached_offline_only
        Reached.OTHER -> R.string.reached_other
    },
)

/**
 * "How far did the game get?": one rounded glass field that opens a short list, one tap to choose, same look as [SymptomPicker]. The answer is one fixed code in the report.
 */
@Composable
fun ReachedPicker(selected: Reached?, onSelect: (Reached) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.reached_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            Row(
                Modifier.fillMaxWidth().height(48.dp).glass(shape).clickable { open = true }.padding(start = 18.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    selected?.let { reachedLabel(it) } ?: stringResource(R.string.reached_hint),
                    color = if (selected == null) Color.White.copy(alpha = 0.6f) else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(if (open) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown, contentDescription = null, tint = Color.White.copy(alpha = 0.8f))
            }
            BackdropMenu(expanded = open, onDismissRequest = { open = false }) {
                Reached.entries.forEach { reached ->
                    val on = reached == selected
                    Row(
                        Modifier.fillMaxWidth().clickable { onSelect(reached); open = false }.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = if (on) KindBlue else Color.Transparent, modifier = Modifier.size(18.dp))
                        Text(reachedLabel(reached), color = if (on) KindBlue else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}
