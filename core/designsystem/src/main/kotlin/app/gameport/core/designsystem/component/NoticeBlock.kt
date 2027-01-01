package app.gameport.core.designsystem.component

import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.heightIn
import app.gameport.core.designsystem.theme.Dimens
import androidx.compose.ui.graphics.takeOrElse
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * One message of a page: its dot colour, a short [title] (when there is one), the words, and what answers it. [textColor] makes the words stand out, [warning] is what must
 * not be missed, on its own line in orange.
 */
data class NoticeLine(
    val text: String,
    val title: String? = null,
    val dot: Color = CompatOrange,
    val actions: (@Composable () -> Unit)? = null,
    val textColor: Color = Color.Unspecified,
    val warning: String? = null,
    /** A mark in the colour of [dot], in the place of the dot. */
    val icon: ImageVector? = null,
    /** The colour of the [title]; white unless it is what must be seen first. */
    val titleColor: Color = Color.White,
)

/**
 * The messages of a page in one quiet block, a line for each. [blocking] outlines it in red: something stops the player. Draws nothing without a line, and decides nothing: what
 * is told, and when, stays with the page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoticeBlock(lines: List<NoticeLine>, modifier: Modifier = Modifier, blocking: Boolean = false) {
    if (lines.isEmpty()) return
    Column(
        modifier.fillMaxWidth().heightIn(min = Dimens.MainActionHeight).glass(Shapes.Card)
            .then(if (blocking) Modifier.border(1.dp, DangerRed, Shapes.Card) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        lines.forEach { line ->
            // What answers a line goes to its far end, or under its words when there is no room beside them.
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.weight(1f, fill = true).align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (line.icon == null) Box(Modifier.size(8.dp).clip(CircleShape).background(line.dot))
                    else Icon(line.icon, contentDescription = null, tint = line.dot, modifier = Modifier.size(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            buildAnnotatedString {
                                line.title?.let {
                                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = line.titleColor)) { append(it) }
                                    // Beside a mark, the title stands on its own line above the words.
                                    append(if (line.icon == null) "  " else "\n")
                                }
                                append(line.text)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = line.textColor.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
                        )
                        line.warning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CompatOrange) }
                    }
                }
                line.actions?.let { actions -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() } }
            }
        }
    }
}
