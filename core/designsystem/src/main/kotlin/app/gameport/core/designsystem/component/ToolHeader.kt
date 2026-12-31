package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.shell.TourHelpButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.TourKind

/** The margin at each side of a page [width] wide. */
fun pageSide(width: Dp): Dp = if (width < Dimens.CompactWidth) Dimens.PageSideCompact else Dimens.PageSide

/** The mark of a page or of a part of it: an icon on a small square of glass. */
@Composable
fun MarkTile(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(modifier.size(Dimens.Control).glass(Shapes.Row), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

/** The title of a part of a page, behind its mark, with something at the far end when given. */
@Composable
fun MarkTitle(icon: ImageVector, title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        MarkTile(icon)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        trailing?.invoke()
    }
}

/**
 * The header of a page opened from the tools of the app: the back arrow, the mark, the title (which wraps rather than pushing the rest out), a line under it, the action of the page
 * and its help. On a narrow window the mark is left out and the action goes under the title.
 */
@Composable
fun ToolHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tour: TourKind? = null,
    action: (@Composable () -> Unit)? = null,
    mark: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val narrow = maxWidth < Dimens.CompactWidth
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onClick = onBack, modifier = Modifier.focusRing(Shapes.Pill))
                if (!narrow) mark?.invoke()
                Column(Modifier.weight(1f)) {
                    Text(title, style = if (narrow) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!narrow) action?.invoke()
                if (tour != null) TourHelpButton(tour)
            }
            if (narrow) action?.invoke()
        }
    }
}
