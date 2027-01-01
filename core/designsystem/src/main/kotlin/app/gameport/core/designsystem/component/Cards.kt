package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** A block of a page on the one glass. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.glass(Shapes.Card).padding(padding), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/**
 * The title of a section: its mark, the name (in spaced capitals, or as written when [caps] is false) and, when given, a counter and a progress bar in the section's [color], then something at the far end.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = Color.Unspecified,
    count: String? = null,
    progress: Float? = null,
    caps: Boolean = true,
    /** The count stands right after the title instead of at the end of the line. */
    countBeside: Boolean = false,
    /** A label right after the count. */
    badge: (@Composable () -> Unit)? = null,
    /** A fine line fills the room before [trailing]. */
    rule: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color
    BoxWithConstraints(modifier.fillMaxWidth()) {
    // Where the line is too short for what stands at its end, that goes under it.
    val under = trailing != null && progress != null && maxWidth < TRAILING_FROM
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(
            if (caps) title.uppercase() else title,
            if (progress == null && !countBeside && !rule) Modifier.weight(1f) else Modifier,
            style = if (caps) MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp) else MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
        )
        if (count != null) Text(count, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = tint, maxLines = 1, softWrap = false)
        badge?.invoke()
        if (progress != null) {
            Box(Modifier.weight(1f).height(5.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(tint))
            }
        }
        if (rule) Box(Modifier.weight(1f).height(1.dp).background(Color.White.copy(alpha = 0.16f)))
        if (!under) trailing?.invoke()
    }
    if (under) trailing?.invoke()
    }
    }
}

private val TRAILING_FROM = 480.dp
