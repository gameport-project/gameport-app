package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.shell.HeaderBack
import app.gameport.core.designsystem.shell.LocalShellState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import app.gameport.core.designsystem.shell.TourHelpButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.TourKind

/** The mark of a page or of a part of it: an icon on a small square of glass. */
@Composable
fun MarkTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    Box(modifier.size(Dimens.Control).glass(Shapes.Row), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint, modifier = Modifier.size(20.dp))
    }
}

/** The title of a part of a page, behind its mark, with something at the far end when given. */
@Composable
fun MarkTitle(icon: ImageVector, title: String, modifier: Modifier = Modifier, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        MarkTile(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold))
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

/**
 * The header of a page: the back arrow (in the header of the app where there is one, in the place of the logo), the mark, the title (which wraps rather than pushing the rest out), a line under it, the action of the page and its help.
 * On a narrow window the mark is left out, and a page with an action puts it and the help on a line of their own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tour: TourKind? = null,
    action: (@Composable () -> Unit)? = null,
    mark: (@Composable () -> Unit)? = null,
) {
    val shell = LocalShellState.current != null
    if (shell) HeaderBack(onBack)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val narrow = maxWidth < Dimens.CompactWidth
        Column(Modifier.padding(vertical = Dimens.PageTop), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!shell) BackButton(onClick = onBack)
                if (!narrow) mark?.invoke()
                Column(Modifier.weight(1f)) {
                    Text(title, style = if (narrow) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!narrow || action == null) {
                    action?.invoke()
                    if (tour != null) TourHelpButton(tour)
                }
            }
            if (narrow && action != null) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    action?.invoke()
                    if (tour != null) TourHelpButton(tour)
                }
            }
        }
    }
}
