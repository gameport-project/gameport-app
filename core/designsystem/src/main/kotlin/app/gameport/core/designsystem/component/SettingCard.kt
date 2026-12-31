package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.GlassFill
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/** The room the name and the words of a setting need beside its control. */
private val TEXT_ROOM = 240.dp

/**
 * One setting on its own card: a mark, its name and what it does, its [control] at the far end, then whatever goes with it in [content].
 * With a [controlWidth], the control goes under the words when the card is too narrow to hold both; without one it always stays beside them.
 */
@Composable
fun SettingCard(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    tint: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    controlWidth: Dp? = null,
    control: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val card: @Composable (Boolean) -> Unit = { beside ->
        Column(
            Modifier.fillMaxWidth().then(if (onClick != null) Modifier.focusRing(Shapes.Card) else Modifier).glass(Shapes.Card).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 12.dp),
            // A card shorter than its least height keeps what it holds in the middle.
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Box(Modifier.size(36.dp).clip(Shapes.Cover).background(GlassFill), Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint, modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (beside) control?.invoke()
            }
            if (!beside) control?.invoke()
            content()
        }
    }
    // The card is only measured when it may stack: a measured box cannot answer intrinsic size questions.
    if (controlWidth == null) Box(modifier.fillMaxWidth()) { card(true) }
    else BoxWithConstraints(modifier.fillMaxWidth()) { card(maxWidth >= controlWidth + TEXT_ROOM) }
}

/** A setting with a button or a list beside its words, and under them where the card is too narrow for both. */
@Composable
fun AdaptiveSettingRow(title: String, modifier: Modifier = Modifier, text: String? = null, icon: ImageVector? = null, control: @Composable () -> Unit) {
    SettingCard(title, modifier, text, icon, controlWidth = 240.dp, control = control)
}

/** A line inside a card that says something about it: a note or a doubt, in [color], with its mark. */
@Composable
fun NoteLine(text: String, icon: ImageVector, color: Color, style: TextStyle = MaterialTheme.typography.bodySmall) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(text, color = color, style = style)
    }
}
