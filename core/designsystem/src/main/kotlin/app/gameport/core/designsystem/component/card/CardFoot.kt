package app.gameport.core.designsystem.component.card

import android.os.SystemClock
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.onFocusChanged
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
 * The foot of an owned game's or a port's cover: the name and, once the card is open, the rolling line ([lines], asked only then) and the buttons. [panel] lays the shade
 * of the open face behind them. A cover too small for the line keeps its name and buttons.
 */
@Composable
fun BoxScope.CardFoot(frame: CardFrame, name: String, showName: Boolean, lines: @Composable () -> List<CardLine>, actions: List<CardAction>, panel: Boolean = true) {
    val scale = frame.scale
    val open = frame.open
    val face = frame.face
    val side = 8.dp * scale
    val held = remember { ButtonHold() }
    if (!open) held.focused = false
    // Read while composing: a button that is about to leave still has the focus here.
    val change = remember(actions.map { it.kind.name + it.label }) { held.changed(frame.focused) }
    LaunchedEffect(change) { if (change.refocus) frame.refocus() }
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .drawBehind {
                if (face > 0f && panel) {
                    val top = (34.dp.toPx() / size.height).coerceIn(0f, 1f)
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, top to CardColors.Night.copy(alpha = 0.82f), 1f to CardColors.Night.copy(alpha = 0.9f)), alpha = face)
                }
            }
            .padding(start = side, end = side, bottom = side, top = 30.dp * scale * face),
    ) {
        if (showName) CardName(name, scale, Modifier.rise(open)) else frame.Face(folds = true) { CardName(name, scale, Modifier.rise(open)) }
        frame.Face(folds = true) {
            Column {
                val said = if (frame.width >= COMPACT_COVER) lines() else emptyList()
                if (said.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp * scale))
                    RollingLine(said, rolling = true, modifier = Modifier.rise(open, delayMillis = 50), scale = scale)
                }
                if (actions.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp * scale))
                    CardButtonRow(
                        actions, width = frame.width - side * 2, scale = scale,
                        modifier = Modifier.onFocusChanged { held.focused = it.hasFocus }, accepts = held::accepts,
                    ) { index ->
                        (if (index == 0) frame.firstButton else frame.otherButton)
                            .rise(open, delayMillis = if (index == 0) 70 else 150, from = 14.dp, fromScale = 0.6f, damping = 0.5f)
                    }
                }
            }
        }
    }
}

/** What the buttons of a card remember from one set of them to the next. */
private class ButtonHold {
    var focused = false
    private var seen = false
    private var changedAt = 0L

    /** One change of the set: [refocus] when a button had the focus, which the card takes back. */
    class Change(val refocus: Boolean)

    fun changed(cardFocused: Boolean): Change {
        if (!seen) {
            seen = true
            return Change(false)
        }
        changedAt = SystemClock.uptimeMillis()
        return Change(focused && cardFocused)
    }

    /** A press made just after a button changed its role was meant for the one before. */
    fun accepts(): Boolean = SystemClock.uptimeMillis() - changedAt >= SETTLE_MS

    private companion object {
        const val SETTLE_MS = 600L
    }
}
