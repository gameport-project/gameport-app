package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.KindBlue

/**
 * A choice among a few on its card, always showing which is taken, with its legend. The choices stand beside the words, and under them where the card is too narrow for both;
 * with [dropdown] (a list that may grow) a button opens the list. [note] and [warning] are said under it in [accent], [extra] goes with the choice.
 */
@Composable
fun ChoiceCard(
    title: String,
    text: String,
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = KindBlue,
    note: String? = null,
    warning: String? = null,
    accent: Color = CompatOrange,
    dropdown: Boolean = false,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    // What the pills need for their words, to tell whether they fit beside the legend.
    val needed = labels.sumOf { it.length * 7 + 24 }.dp
    SettingCard(
        title = title,
        modifier = modifier,
        text = text,
        icon = icon,
        tint = tint,
        controlWidth = if (dropdown) null else needed,
        control = if (dropdown) null else ({
            SegmentedPills(labels.indices.toList(), selected, { labels[it] }, onSelect)
        }),
    ) {
        if (dropdown) {
            MenuButton(labels.getOrElse(selected) { "" }, null) { close ->
                labels.forEachIndexed { index, label -> BackdropMenuItem(label, { close(); onSelect(index) }, selected = index == selected) }
            }
        }
        if (note != null) NoteLine(note, Icons.Filled.Info, accent, MaterialTheme.typography.bodyMedium)
        if (warning != null) NoteLine(warning, Icons.Filled.Warning, accent)
        extra?.invoke(this)
    }
}
