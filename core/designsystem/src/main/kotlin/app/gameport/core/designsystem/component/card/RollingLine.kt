package app.gameport.core.designsystem.component.card

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.designsystem.theme.LocalHoverAnimation
import app.gameport.core.model.HoverAnimation
import kotlinx.coroutines.delay

/** The mark before the words of a line. */
sealed interface LineIcon {
    data class Vector(val image: ImageVector) : LineIcon

    data class Verdict(val glyph: Glyph) : LineIcon

    data object Spinner : LineIcon
}

/** One fact about a game: an icon in [tint] and a few words. */
data class CardLine(val text: String, val icon: LineIcon, val tint: Color)

/**
 * One line that says [lines] one after the other while [rolling], each rising in the place of the last one, from the first each time. A single line, or the hover
 * animation set to none, does not move.
 */
@Composable
fun RollingLine(lines: List<CardLine>, rolling: Boolean, modifier: Modifier = Modifier, scale: Float = 1f) {
    if (lines.isEmpty()) return
    val hover = LocalHoverAnimation.current
    var step by remember(rolling) { mutableIntStateOf(0) }
    LaunchedEffect(rolling, lines.size, hover) {
        if (!rolling || lines.size < 2 || hover == HoverAnimation.NONE) return@LaunchedEffect
        while (true) {
            delay(ROLL_MS)
            step++
        }
    }
    Box(modifier.fillMaxWidth().height(LINE_HEIGHT * scale).clipToBounds(), contentAlignment = Alignment.CenterStart) {
        AnimatedContent(
            targetState = step % lines.size,
            transitionSpec = {
                if (hover == HoverAnimation.FULL) (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                else ContentTransform(fadeIn(), fadeOut())
            },
            label = "rolling line",
        ) { index -> Line(lines.getOrElse(index) { lines.first() }, scale) }
    }
}

@Composable
private fun Line(line: CardLine, scale: Float) {
    Row(Modifier.fillMaxWidth().height(LINE_HEIGHT * scale), horizontalArrangement = Arrangement.spacedBy(5.dp * scale), verticalAlignment = Alignment.CenterVertically) {
        val size = 12.dp * scale
        when (val icon = line.icon) {
            is LineIcon.Vector -> Icon(icon.image, contentDescription = null, tint = line.tint, modifier = Modifier.size(size))
            is LineIcon.Verdict -> Box(Modifier.size(size), contentAlignment = Alignment.Center) { CompatGlyph(icon.glyph, line.tint, height = size * 0.75f) }
            LineIcon.Spinner -> CircularProgressIndicator(Modifier.size(size), color = line.tint, strokeWidth = 1.5.dp)
        }
        Text(
            line.text,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = 11.sp * scale, fontWeight = FontWeight.SemiBold, shadow = TextShade),
        )
    }
}

internal val TextShade = Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 1f), blurRadius = 4f)
val LINE_HEIGHT = 18.dp
private const val ROLL_MS = 2_000L
