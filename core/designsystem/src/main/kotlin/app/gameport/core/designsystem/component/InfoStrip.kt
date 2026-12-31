package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.theme.GlassBorder
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/** Under this width of the strip, its two halves stand one above the other. */
private val ONE_ROW_WIDTH = 680.dp

/** The facts of a page in one quiet strip without a title: the [facts] (a label over a value) at the left, what was measured or said of it ([end]) at the right. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InfoStrip(facts: List<Pair<String, String>>, modifier: Modifier = Modifier, end: (@Composable (Modifier) -> Unit)? = null) {
    val words: @Composable (Modifier) -> Unit = { place ->
        FlowRow(place, horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            facts.forEach { (label, value) ->
                Column(Modifier.padding(end = 6.dp)) {
                    Text(label, style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 18.sp))
                }
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth().glass(Shapes.Card).padding(horizontal = 16.dp, vertical = if (end == null) 11.dp else 7.dp)) {
        if (end == null) {
            words(Modifier.fillMaxWidth())
        } else if (maxWidth >= ONE_ROW_WIDTH) {
            Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 38.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                words(Modifier.weight(0.45f))
                Box(Modifier.width(1.dp).fillMaxHeight().background(GlassBorder))
                end(Modifier.weight(0.55f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                words(Modifier.fillMaxWidth())
                Box(Modifier.fillMaxWidth().height(1.dp).background(GlassBorder))
                end(Modifier.fillMaxWidth())
            }
        }
    }
}

/** One measure: a value in its colour, a few words after it, and a bar when there is a share to show. [tip] opens under the pointer or the focus. */
data class Measure(val value: String, val detail: String, val color: Color, val share: Float?, val tip: String)

/** The measures side by side, each as wide as the others. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasureRow(measures: List<Measure>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        measures.forEach { measure ->
            val state = rememberTooltipState()
            var focused by remember { mutableStateOf(false) }
            LaunchedEffect(focused) { if (focused) state.show() else state.dismiss() }
            Box(Modifier.weight(1f)) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                    tooltip = { PlainTooltip { Text(measure.tip) } },
                    state = state,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.focusable(),
                ) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(measure.value, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = measure.color, maxLines = 1)
                            Text(measure.detail, Modifier.alignByBaseline(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        measure.share?.let { share ->
                            Box(Modifier.fillMaxWidth().height(3.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.16f))) {
                                Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(measure.color))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Why there is nothing to measure: a round icon, a title and a sentence. */
@Composable
fun StripNote(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Column {
            Text(title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, lineHeight = 16.sp))
            Text(text, style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A small fact of a line under the labels of a page: its icon, what it is, and the value in bold. */
@Composable
fun MetaItem(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) muted else tint, modifier = Modifier.size(14.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = muted)
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
    }
}
