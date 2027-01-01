package app.gameport.core.designsystem.component.card

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes

/** How a button of a card looks: [MAIN] the wide light one, [UPDATE] and [PATCH] the coloured round ones. */
enum class CardButtonKind { MAIN, UPDATE, PATCH }

/** One thing a card can do. [label] is written on the wide button and said by the round ones. */
class CardAction(val label: String, val icon: ImageVector, val kind: CardButtonKind = CardButtonKind.MAIN, val onClick: () -> Unit)

/** Under this width the wide button keeps its icon only. */
private val LABEL_ROOM = 56.dp

/**
 * The buttons at the foot of a highlighted card: the main one takes what the round ones leave of [width]. [button] gives each of them what it needs to be reached
 * and to appear.
 */
@Composable
fun CardButtonRow(
    actions: List<CardAction>,
    width: Dp,
    scale: Float,
    modifier: Modifier = Modifier,
    /** False to let a press go by. */
    accepts: () -> Boolean = { true },
    button: @Composable (index: Int) -> Modifier = { Modifier },
) {
    val height = 30.dp * scale
    val gap = 6.dp * scale
    val wideRoom = width - (height + gap) * (actions.size - 1)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        actions.forEachIndexed { index, action ->
            val own = button(index)
            val press = { if (accepts()) action.onClick() }
            if (action.kind == CardButtonKind.MAIN) {
                Row(
                    Modifier.weight(1f).then(own).height(height).focusRing(Shapes.Pill).clip(Shapes.Pill).background(CardColors.Light).clickable(onClick = press)
                        .semantics(mergeDescendants = true) { contentDescription = action.label },
                    horizontalArrangement = Arrangement.spacedBy(6.dp * scale, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(action.icon, contentDescription = null, tint = CardColors.LightInk, modifier = Modifier.size(14.dp * scale))
                    if (wideRoom >= LABEL_ROOM) Text(action.label, color = CardColors.LightInk, fontSize = 12.sp * scale, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Box(
                    own.size(height).focusRing(CircleShape).clip(CircleShape)
                        .background(if (action.kind == CardButtonKind.PATCH) CardColors.Patch else CardColors.Ready)
                        .clickable(onClick = press),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(action.icon, contentDescription = action.label, tint = Color.White, modifier = Modifier.size(16.dp * scale))
                }
            }
        }
    }
}

/** The round heart of the wishlist: full and red when the game is on it. */
@Composable
fun HeartButton(wished: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    Box(
        modifier.size(size).focusRing(CircleShape).clip(CircleShape).background(CardColors.ButtonFill)
            .border(1.5.dp, if (wished) CardColors.Wished else CardColors.ButtonEdge, CircleShape)
            .clickable(onClick = onClick).padding(1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (wished) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = label,
            tint = if (wished) CardColors.Wished else Color.White,
            modifier = Modifier.size(size / 2),
        )
    }
}
