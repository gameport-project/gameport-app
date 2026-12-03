package app.gameport.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.gameport.core.designsystem.BellCard
import app.gameport.core.designsystem.GlassIconButton
import app.gameport.core.designsystem.PerformanceTeal

/**
 * The button of the game page that says the image size or the frame rate was changed for this game, and leads to the Performance page. Pointing at it (a mouse, or a controller's ray)
 * opens a small card under it with what was changed. [resolution] is the percentage of the screen (0 when it was not changed) and [refresh] the rate in Hz (0 when it was not changed).
 */
@Composable
fun PerformanceShortcut(resolution: Int, refresh: Int, onClick: () -> Unit, enabled: Boolean, fill: Brush, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var closed by remember { mutableStateOf(false) }
    // The cross of the card keeps it away until the pointer has left the button and come back.
    if (!hovered && closed) closed = false
    Box(modifier.hoverable(source)) {
        GlassIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(40.dp).background(fill, CircleShape)) {
            Icon(Icons.Filled.Speed, contentDescription = stringResource(R.string.gameperf_button), tint = PerformanceTeal)
        }
        if (hovered && !closed) {
            // The card's right edge is the button's, so the arrow, 20 dp in from that edge, stands on the button's centre.
            val density = LocalDensity.current
            val gap = with(density) { 6.dp.roundToPx() }
            val margin = with(density) { 8.dp.roundToPx() }
            val position = remember(gap, margin) {
                object : PopupPositionProvider {
                    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
                        IntOffset((anchorBounds.right - popupContentSize.width).coerceAtLeast(margin), anchorBounds.bottom + gap)
                }
            }
            Popup(popupPositionProvider = position, properties = PopupProperties(focusable = false)) {
                BellCard(
                    title = stringResource(R.string.gameperf_hover_title),
                    closeLabel = stringResource(R.string.gameperf_hover_close),
                    arrowOffsetPx = with(density) { 20.dp.toPx() },
                    onClose = { closed = true },
                    minWidth = 220.dp,
                    maxWidth = 280.dp,
                ) {
                    if (resolution != 0) TunedLine(stringResource(R.string.gameperf_hover_resolution), stringResource(R.string.gameperf_hover_percent, resolution))
                    if (refresh != 0) TunedLine(stringResource(R.string.gameperf_hover_refresh), stringResource(R.string.gameperf_hover_hertz, refresh))
                }
            }
        }
    }
}

/** One changed setting: a coloured dot, its name, and its value in the Performance colour. */
@Composable
private fun TunedLine(name: String, value: String) {
    Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(PerformanceTeal, CircleShape))
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color.White)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = PerformanceTeal)
    }
}
