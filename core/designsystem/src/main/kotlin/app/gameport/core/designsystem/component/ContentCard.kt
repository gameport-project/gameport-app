package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.Art

/** Steam's header picture. */
private const val PICTURE_RATIO = 460f / 215f

/**
 * One piece of content of a game: its picture, its name, where it stands, a bar while it is being fetched, and its one button. [dimmed] greys the picture of what the account
 * does not have.
 */
@Composable
fun ContentCard(
    art: Art,
    name: String,
    status: String,
    modifier: Modifier = Modifier,
    statusColor: Color = Color.Unspecified,
    dimmed: Boolean = false,
    progress: Float? = null,
    button: (@Composable (Modifier) -> Unit)? = null,
) {
    Column(modifier.glass(Shapes.Row).clip(Shapes.Row)) {
        Box(Modifier.fillMaxWidth().aspectRatio(PICTURE_RATIO).background(Color.White.copy(alpha = 0.06f))) {
            GameImage(art = art, contentDescription = null, modifier = Modifier.fillMaxWidth().aspectRatio(PICTURE_RATIO).clip(Shapes.Cover).alpha(if (dimmed) 0.45f else 1f), colorFilter = if (dimmed) grey else null)
        }
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(status, style = MaterialTheme.typography.labelSmall, color = if (statusColor == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else statusColor, maxLines = 2)
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().height(4.dp)) }
            button?.invoke(Modifier.fillMaxWidth())
        }
    }
}

private val grey = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
