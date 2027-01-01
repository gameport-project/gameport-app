package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The width and the padding of the windows of the app, and the height of their buttons. */
val WindowWidth = 518.dp
val WindowPadding = 22.dp
val WindowButtonHeight = 36.dp

/** A window with its mark on a tile, its title, what it is about, and buttons that share its width and are always in view. */
@Composable
fun WindowDialog(
    onDismissRequest: () -> Unit,
    icon: ImageVector,
    title: String,
    buttons: List<@Composable (Modifier) -> Unit>,
    text: String? = null,
    maxHeight: Dp = Dp.Unspecified,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    BackdropDialog(
        onDismissRequest = onDismissRequest,
        title = { TiledDialogTitle(icon, title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (text != null) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                content?.invoke(this)
            }
        },
        pinned = { SharedDialogButtons(buttons) },
        minWidth = WindowWidth,
        maxWidth = WindowWidth,
        padding = WindowPadding,
        maxHeight = if (maxHeight != Dp.Unspecified) maxHeight else app.gameport.core.designsystem.layout.dialogMaxHeight(0.85f),
    )
}

/** The answers of a window as pills side by side, on as many lines as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(items: List<T>, selected: (T) -> Boolean, label: @Composable (T) -> String, onClick: (T) -> Unit, caption: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (caption != null) Text(caption, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item -> FilterPill(label(item), selected(item), { onClick(item) }, Modifier.heightIn(min = WindowButtonHeight), solid = true) }
        }
    }
}
