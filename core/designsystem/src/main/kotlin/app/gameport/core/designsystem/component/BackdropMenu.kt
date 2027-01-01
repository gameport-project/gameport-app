package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.LocalWindowHaze
import app.gameport.core.designsystem.shell.pageBlurForMenu
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.windowGlass

/** Opens under the right edge of its button and never runs off the window. */
private object BelowButton : PopupPositionProvider {
    private const val GAP = 6

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = (anchorBounds.bottom + GAP).coerceAtMost((windowSize.height - popupContentSize.height).coerceAtLeast(0))
        return IntOffset(x, y)
    }
}

/**
 * A menu that opens against the button that carries it, as a stock menu does, but on the background the player chose for the app, with the same
 * rounded corners and fine outline as the windows. The stock menu keeps a band of its own above and below its entries, which stays see-through
 * under any colour given to the entries: this one paints the whole surface. Put it in the same box as its button.
 */
@Composable
fun BackdropMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (!expanded) return
    val shape = Shapes.Window
    // The same blurred glass as the windows: inside one the blur is already given, on a page it is the page's.
    val pageBlur = pageBlurForMenu()
    val blur = LocalWindowHaze.current ?: pageBlur
    Popup(popupPositionProvider = BelowButton, onDismissRequest = onDismissRequest, properties = PopupProperties(focusable = true)) {
      // A popup is a window of its own, outside the surface of the page: its text would be black without a colour given here.
      CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, LocalWindowHaze provides blur) {
        Column(
            Modifier
                .shadow(8.dp, shape)
                .windowGlass(shape)
                .width(IntrinsicSize.Max)
                .widthIn(max = 360.dp)
                // Every entry of a list taller than the window stays reachable.
                .heightIn(max = dialogMaxHeight(0.6f))
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            content = content,
        )
      }
    }
}

/** One entry of a [BackdropMenu]: its name, what it means under it when there is something to say, checked and lit when chosen, and what can be done to it at the far end. */
@Composable
fun BackdropMenuItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    text: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f)
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(Shapes.Pill)
            .clip(Shapes.Pill)
            .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = color)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
        trailing?.invoke()
    }
}
