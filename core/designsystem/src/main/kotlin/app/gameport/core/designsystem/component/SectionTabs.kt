package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.InkMuted
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One tab of [SectionTabs]. [tint] is the colour of its icon while it is not the chosen one. */
data class SectionTab(val label: String, val icon: ImageVector? = null, val tint: Color = Color.Unspecified)

/**
 * The tabs of the app, the only ones: rounded at the top, the chosen one lightly filled with a stripe of the accent under it, and a fine line under the whole row. More than the
 * window holds scroll sideways. [line] is off where the tabs share a line with other controls: they then take only their own width.
 */
@Composable
fun SectionTabs(tabs: List<SectionTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, line: Boolean = true) {
    SectionTabs(tabs, setOf(selected), onSelect, modifier, line)
}

/** The same where several can be chosen at once. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SectionTabs(tabs: List<SectionTab>, selected: Set<Int>, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, line: Boolean = true) {
    // A tab chosen with the shoulder buttons may be past the edge: it is brought into view. Only on a change, so that coming back to the page moves nothing.
    val requesters = remember(tabs.size) { List(tabs.size) { BringIntoViewRequester() } }
    val only = selected.singleOrNull()
    var shown by rememberSaveable { mutableStateOf(only) }
    LaunchedEffect(only) {
        if (only != shown) {
            shown = only
            if (only != null) requesters.getOrNull(only)?.bringIntoView()
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    val under = if (line) {
        Modifier.fillMaxWidth().drawBehind { drawRect(LineColour, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx())) }
    } else {
        Modifier
    }
    Box(modifier.then(under)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEachIndexed { index, tab ->
                val chosen = index in selected
                val ink = if (chosen) Color.White else InkMuted
                Row(
                    Modifier
                        .height(TAB_HEIGHT)
                        .bringIntoViewRequester(requesters[index])
                        .focusRing(TabShape)
                        .clip(TabShape)
                        .background(if (chosen) ChosenFill else Color.Transparent)
                        .drawBehind { if (chosen) drawRect(accent, topLeft = Offset(0f, size.height - STRIPE.toPx()), size = Size(size.width, STRIPE.toPx())) }
                        .selectable(chosen, role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tab.icon?.let {
                        Icon(it, contentDescription = null, tint = if (chosen) accent else if (tab.tint == Color.Unspecified) ink else tab.tint, modifier = Modifier.size(16.dp))
                    }
                    Text(tab.label, color = ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

private val TAB_HEIGHT = 44.dp
private val STRIPE = 3.dp
private val TabShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
private val ChosenFill = Color.White.copy(alpha = 0.08f)
private val LineColour = Color.White.copy(alpha = 0.16f)
