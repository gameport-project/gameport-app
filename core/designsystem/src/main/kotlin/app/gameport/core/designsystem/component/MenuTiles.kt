package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.layout.windowSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/** An entry of a page's menu: its icon in [tint], its words, and a small mark in the corner when [badge] is given. */
class MenuTile(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val tint: Color = Color.White,
    val enabled: Boolean = true,
    val badge: Color? = null,
    /** A second line under the label: what the entry holds now. */
    val detail: String? = null,
)

/** Under this width three tiles to a row would cut their words. */
private val THREE_COLUMNS_WIDTH = 330.dp
private val SHORT_WINDOW = 600.dp

/** The entries of a page's menu as tiles, two or three to a row by the width, all of a row as tall as the tallest. */
@Composable
fun MenuGrid(tiles: List<MenuTile>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = if (maxWidth < THREE_COLUMNS_WIDTH) 2 else 3
        // In a short window such as a headset's, the tiles are lower so the whole menu shows.
        val low = windowSize().height < SHORT_WINDOW
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { Tile(it, low, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Tile(tile: MenuTile, low: Boolean, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.alpha(if (tile.enabled) 1f else 0.45f).glass(Shapes.Row)
            // A controller's focus is outlined in the tile's own colour.
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, tile.tint, Shapes.Row) else Modifier)
            .clickable(enabled = tile.enabled, role = Role.Button, onClick = tile.onClick),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = if (low) 76.dp else 96.dp).padding(horizontal = 6.dp, vertical = if (low) 5.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (low) 2.dp else 4.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(if (low) 30.dp else 38.dp).clip(Shapes.Cover).background(tile.tint.copy(alpha = 0.18f)), Alignment.Center) {
                Icon(tile.icon, contentDescription = null, tint = tile.tint, modifier = Modifier.size(if (low) 18.dp else 20.dp))
            }
            Text(tile.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (tile.detail != null) {
                Text(tile.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (tile.badge != null) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(10.dp).clip(CircleShape).background(tile.badge))
    }
}
