package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.InkMuted
import app.gameport.core.designsystem.theme.MessageBlocking
import app.gameport.core.designsystem.theme.MessageInfo
import app.gameport.core.designsystem.theme.MessageWarning
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

enum class MessageTone { WARNING, INFO, BLOCKING }

/** One message of a page: a bold [title], its [text] and, when it asks for something, its buttons at the right. */
class MessageLine(
    val tone: MessageTone,
    val title: String,
    val text: String,
    val actions: (@Composable RowScope.() -> Unit)? = null,
)

/** The messages of a page in one quiet block, one line each, beside its main button. A blocking one outlines the block in red. */
@Composable
fun MessageBlock(lines: List<MessageLine>, modifier: Modifier = Modifier) {
    if (lines.isEmpty()) return
    val blocking = lines.any { it.tone == MessageTone.BLOCKING }
    Column(
        modifier
            .heightIn(min = Dimens.MainActionHeight)
            .glass(Shapes.Card)
            .then(if (blocking) Modifier.border(1.dp, MessageBlocking, Shapes.Card) else Modifier)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        lines.forEach { line ->
            Row(Modifier.heightIn(min = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val dot = when (line.tone) {
                    MessageTone.WARNING -> MessageWarning
                    MessageTone.INFO -> MessageInfo
                    MessageTone.BLOCKING -> MessageBlocking
                }
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(line.title) }
                        append("   ")
                        withStyle(SpanStyle(color = InkMuted)) { append(line.text) }
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                line.actions?.invoke(this)
            }
        }
    }
}
