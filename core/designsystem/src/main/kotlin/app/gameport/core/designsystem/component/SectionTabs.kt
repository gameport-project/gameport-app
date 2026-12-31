package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes

/** One tab of [SectionTabs]. [tint] is the colour of its icon while it is not the chosen one. */
data class SectionTab(val label: String, val icon: ImageVector, val tint: Color = Color.Unspecified)

/** The parts of a page as pills with an icon, the chosen one filled, no line under them. More than the window holds scroll sideways. */
@Composable
fun SectionTabs(tabs: List<SectionTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    SectionTabs(tabs, setOf(selected), onSelect, modifier)
}

/** The same where several can be chosen at once. */
@Composable
fun SectionTabs(tabs: List<SectionTab>, selected: Set<Int>, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        tabs.forEachIndexed { index, tab ->
            val chosen = index in selected
            val ink = if (chosen) MaterialTheme.colorScheme.onPrimary else Color.White
            Row(
                Modifier
                    .height(TAB_HEIGHT)
                    .focusRing(Shapes.Pill)
                    .clip(Shapes.Pill)
                    .background(if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(chosen, role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(tab.icon, contentDescription = null, tint = if (chosen || tab.tint == Color.Unspecified) ink else tab.tint, modifier = Modifier.size(16.dp))
                Text(tab.label, color = ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

private val TAB_HEIGHT = 40.dp
