package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.theme.Shapes

/** The title of a window under its mark, set on a tile. */
@Composable
fun TiledDialogTitle(icon: ImageVector, text: String) {
    val tile: @Composable () -> Unit = {
        Box(Modifier.size(44.dp).clip(Shapes.Cover).background(Color.White.copy(alpha = 0.10f)), Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
    val title: @Composable () -> Unit = { Text(text, style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold)) }
    // In a short window the mark goes beside the title, to leave the height to what the window holds.
    if (isShortWindow()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { tile(); title() }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { tile(); title() }
    }
}

@Composable
private fun isShortWindow(): Boolean {
    val height = app.gameport.core.designsystem.layout.LocalAppWindowHeightPx.current
    return height > 0 && with(androidx.compose.ui.platform.LocalDensity.current) { height.toDp() } < SHORT_BELOW
}

private val SHORT_BELOW = 600.dp

/** The title of a window behind its mark. */
@Composable
fun DialogTitle(icon: ImageVector, text: String, tint: Color, textColor: Color = Color.Unspecified, iconSize: Dp = 24.dp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
        Text(text, color = textColor)
    }
}

/**
 * The answers of a window, stacked, each as wide as the window, so no label is cut. A button reserves an invisible margin to reach 48 dp of touch area, which adds to the space
 * between them: it is taken away here, so the space between the buttons is the one that is written.
 */
@Composable
fun DialogButtonColumn(content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Buttons that share the width of a window in one row, and stack where the window is too narrow for their words. Each is given the modifier that places it. */
@Composable
fun SharedDialogButtons(buttons: List<@Composable (Modifier) -> Unit>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (buttons.size > 1 && maxWidth < ROW_FROM) {
            DialogButtonColumn { buttons.forEach { it(Modifier.fillMaxWidth()) } }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons.forEach { it(Modifier.weight(1f)) } }
        }
    }
}

private val ROW_FROM = 400.dp
