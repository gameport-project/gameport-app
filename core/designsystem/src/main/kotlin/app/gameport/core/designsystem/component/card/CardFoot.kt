package app.gameport.core.designsystem.component.card

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The name of a game on its cover: left, two lines at most. */
@Composable
fun CardName(name: String, scale: Float, modifier: Modifier = Modifier, maxLines: Int = 2) {
    Text(
        name,
        modifier.fillMaxWidth(),
        color = Color.White,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontSize = 12.5.sp * scale, lineHeight = 15.sp * scale, fontWeight = FontWeight.Bold, shadow = TextShade),
    )
}

/**
 * The foot of an owned game's or a port's cover: the name and, once the card is open, the rolling line and the buttons. [panel] lays the shade of the open face behind
 * them. A cover too small for the line keeps its name and buttons.
 */
@Composable
fun BoxScope.CardFoot(frame: CardFrame, name: String, showName: Boolean, lines: List<CardLine>, actions: List<CardAction>, panel: Boolean = true) {
    val scale = frame.scale
    val open = frame.open
    val side = 8.dp * scale
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .drawBehind {
                if (open && panel) {
                    val top = (34.dp.toPx() / size.height).coerceIn(0f, 1f)
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, top to CardColors.Night.copy(alpha = 0.82f), 1f to CardColors.Night.copy(alpha = 0.9f)))
                }
            }
            .padding(start = side, end = side, bottom = side, top = if (open) 30.dp * scale else 0.dp),
    ) {
        if (showName || open) CardName(name, scale, Modifier.rise(open))
        if (open) {
            if (frame.width >= COMPACT_COVER && lines.isNotEmpty()) {
                Spacer(Modifier.height(3.dp * scale))
                RollingLine(lines, rolling = true, modifier = Modifier.rise(open, delayMillis = 50), scale = scale)
            }
            if (actions.isNotEmpty()) {
                Spacer(Modifier.height(5.dp * scale))
                CardButtonRow(actions, width = frame.width - side * 2, scale = scale) { index ->
                    (if (index == 0) frame.firstButton else frame.otherButton)
                        .rise(open, delayMillis = if (index == 0) 70 else 150, from = 14.dp, fromScale = 0.6f, damping = 0.5f)
                }
            }
        }
    }
}
