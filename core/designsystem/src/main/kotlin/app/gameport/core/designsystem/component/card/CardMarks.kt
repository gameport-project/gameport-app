package app.gameport.core.designsystem.component.card

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.component.mark
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.CompatLevel

/** The colour of a verdict on a card. */
fun cardVerdictColor(level: CompatLevel): Color = when (level) {
    CompatLevel.WORKS -> CardColors.Works
    CompatLevel.OFFLINE_ONLY, CompatLevel.MIXED -> CardColors.Warning
    CompatLevel.FAILS -> CardColors.Fails
}

/** What the players say of a game, as a round mark on a dark backing. */
@Composable
fun VerdictMark(level: CompatLevel, modifier: Modifier = Modifier, size: Dp = 26.dp) {
    val (_, glyph, words) = mark(level)
    val colour = cardVerdictColor(level)
    val description = stringResource(words)
    Box(
        modifier.size(size).clip(CircleShape).background(CardColors.MarkFill).border(1.dp, colour, CircleShape).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        CompatGlyph(glyph, colour, height = size * if (glyph == Glyph.NO_NETWORK) 0.5f else 0.42f)
    }
}

/** A short word on a card: a demo, a platform, a new arrival. */
@Composable
fun CardTag(label: String, modifier: Modifier = Modifier, fill: Color = CardColors.TagFill, height: Dp = 26.dp, scale: Float = 1f) {
    Box(modifier.height(height).clip(Shapes.Pill).background(fill).padding(horizontal = 10.dp * scale), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 10.5.sp * scale, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** The green bar at the foot of a card while something is coming down or being installed. Without a [fraction] it sweeps. */
@Composable
fun CardProgress(fraction: Float?, modifier: Modifier = Modifier) {
    val sweep by rememberInfiniteTransition(label = "card progress").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "card progress sweep",
    )
    Box(
        modifier.fillMaxWidth().height(4.dp).drawBehind {
            drawRect(Color.White.copy(alpha = 0.25f))
            if (fraction != null) {
                drawRect(CardColors.Ready, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height))
            } else {
                val part = size.width * 0.3f
                drawRect(CardColors.Ready, topLeft = Offset(sweep * (size.width + part) - part, 0f), size = Size(part, size.height))
            }
        },
    )
}
