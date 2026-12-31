package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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

private val TABS_HEIGHT = 48.dp

/**
 * A choice among a few on its card, always showing which is taken, with its legend. With few short choices the tabs stand beside the words; with more, across the card under them;
 * when they do not fit, or with [dropdown] (a list that may grow), a button opens the list. [note] and [warning] are said under it in [accent], [extra] goes with the choice.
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
    inline: Boolean = labels.size <= 3,
    dropdown: Boolean = false,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // What the tabs need for their words: under it they would be cut.
        val needed = labels.sumOf { it.length * 8 + 28 }.dp
        val list = dropdown || needed > maxWidth - 32.dp
        val beside = inline && !list
        SettingCard(
            title = title,
            text = text,
            icon = icon,
            tint = tint,
            controlWidth = needed,
            control = if (beside) ({
                BoxWithConstraints {
                    PillTabs(labels, selected, onSelect, Modifier.width(minOf(needed, maxWidth)), height = TABS_HEIGHT, fitLabels = true)
                }
            }) else null,
        ) {
            if (list) {
                MenuButton(labels.getOrElse(selected) { "" }, null) { close ->
                    labels.forEachIndexed { index, label -> BackdropMenuItem(label, { close(); onSelect(index) }, selected = index == selected) }
                }
            } else if (!beside) {
                PillTabs(labels, selected, onSelect, Modifier.fillMaxWidth(), height = TABS_HEIGHT, textStyle = MaterialTheme.typography.labelMedium, fitLabels = true)
            }
            if (note != null) NoteLine(note, Icons.Filled.Info, accent, MaterialTheme.typography.bodyMedium)
            if (warning != null) NoteLine(warning, Icons.Filled.Warning, accent)
            extra?.invoke(this)
        }
    }
}
