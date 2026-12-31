package app.gameport.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.InkOnLight
import app.gameport.core.designsystem.theme.controlGlass

/**
 * Rounded segmented tabs with a sliding highlight, the chosen one filled. Callers own the selection, so it can be
 * driven by taps here and by shoulder buttons elsewhere.
 */
@Composable
fun PillTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** A lower bar, with a smaller text, where the page has little room. */
    height: androidx.compose.ui.unit.Dp = TAB_HEIGHT,
    textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelLarge,
    /** Each tab takes the share of the width its label needs, instead of the same as the others: for labels of very different lengths, so the longest is not squeezed. */
    fitLabels: Boolean = false,
    /** The colour of the chosen tab; the accent of the player by default. */
    accent: Color? = null,
) {
    val chosen = accent ?: MaterialTheme.colorScheme.primary
    val onChosen = if (chosen.luminance() > 0.5f) InkOnLight else Color.White
    val shape = RoundedCornerShape(50)
    BoxWithConstraints(
        modifier
            .height(height)
            .controlGlass(shape),
    ) {
        // A label counts for its letters and a margin; with equal tabs each counts for one.
        val weights = labels.map { if (fitLabels) (it.length + 6).toFloat() else 1f }
        val totalWeight = weights.sum()
        val tabWidths = weights.map { maxWidth * (it / totalWeight) }
        val tabStarts = tabWidths.runningFold(0.dp) { start, width -> start + width }
        val indicatorOffset by animateDpAsState(tabStarts[selectedIndex], label = "tab indicator")
        val indicatorWidth by animateDpAsState(tabWidths[selectedIndex], label = "tab indicator width")
        Box(
            Modifier
                .offset(x = indicatorOffset)
                .width(indicatorWidth)
                .fillMaxHeight()
                .padding(if (height < TAB_HEIGHT) 3.dp else 4.dp)
                .clip(shape)
                .background(chosen),
        )
        Row(Modifier.fillMaxHeight()) {
            labels.forEachIndexed { index, label ->
                val color by animateColorAsState(
                    if (index == selectedIndex) onChosen else Color.White.copy(alpha = 0.75f),
                    label = "tab text",
                )
                Box(
                    Modifier.width(tabWidths[index]).fillMaxHeight().clip(shape).focusRing(shape).clickable { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = label, color = color, style = textStyle, maxLines = 1)
                }
            }
        }
    }
}

private val TAB_HEIGHT = 44.dp
