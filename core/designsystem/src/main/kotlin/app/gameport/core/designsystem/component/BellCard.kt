package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.GlassBorderStrong
import app.gameport.core.designsystem.theme.LocalBackdropColors
import app.gameport.core.designsystem.theme.LocalGlassTransparency
import app.gameport.core.designsystem.theme.glassWindowVeil

/**
 * The card of a bell: a title with its cross, then [content] one line after another, under the bell with an arrow on its top edge pointing at it. [arrowOffsetPx] is how far the bell's
 * centre is from the right edge of the card, or from its left edge when [arrowOnLeft]. A longer list scrolls under the title instead of being cut. The game page and the home use it.
 */
@Composable
fun BellCard(
    title: String,
    closeLabel: String,
    arrowOffsetPx: Float,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    arrowOnLeft: Boolean = false,
    maxHeight: Dp = Dp.Unspecified,
    minWidth: Dp = 0.dp,
    maxWidth: Dp = 420.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalBackdropColors.current.toList()
    val veil = glassWindowVeil(LocalGlassTransparency.current)
    val offset = with(LocalDensity.current) { arrowOffsetPx.toDp() }
    // One shape for the card and its arrow: the edge is drawn once, all around, so nothing separates the arrow from the card.
    val bubble = remember(offset, arrowOnLeft) { BubbleShape(offset, arrowOnLeft) }
    // The buttons keep the size they are given: without it the cross grows to the 48 dp Android keeps for a finger and sticks out of the card (the game page switches it off for its whole header).
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
    Column(
        // At least as wide as the arrow's place needs: the arrow stands on the straight part of the top edge, never on the rounded corner.
        modifier
            .widthIn(min = maxOf(minWidth, offset + 36.dp), max = maxOf(maxWidth, minWidth, offset + 36.dp))
            .width(IntrinsicSize.Max)
            .background(Brush.linearGradient(colors), bubble)
            .background(veil, bubble)
            .border(1.dp, GlassBorderStrong, bubble)
            .padding(start = 16.dp, end = 16.dp, top = BubbleArrowHeight + 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            GlassIconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize().size(32.dp)) { Icon(Icons.Filled.Close, contentDescription = closeLabel, modifier = Modifier.size(16.dp)) }
        }
        // The title and its cross stay in view; the lines scroll under them when there are more than the card can show.
        Column(
            Modifier.heightIn(max = if (maxHeight == Dp.Unspecified) Dp.Infinity else maxHeight - BubbleArrowHeight - 56.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
    }
}
