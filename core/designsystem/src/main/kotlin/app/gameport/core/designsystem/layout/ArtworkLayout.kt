package app.gameport.core.designsystem.layout

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.pow

/**
 * A soft shadow drawn by stacking rounded rectangles that grow and fade, so it needs no blur. Three of them make a card
 * float: a tight dark one right under its edge, a wide soft one lower down, and a very wide faint one lower still.
 */
fun Modifier.liftedShadow(corner: Dp): Modifier = drawBehind {
    fun layer(spread: Dp, drop: Dp, strength: Float) {
        val steps = 24
        val reach = spread.toPx()
        val lower = drop.toPx()
        val radius = corner.toPx()
        // Each step alone is faint; together they reach [strength] under the card and fade out to nothing at [reach].
        val each = 1f - (1f - strength).pow(1f / steps)
        for (i in 0 until steps) {
            val grow = reach * (1f - i / steps.toFloat()).pow(1.6f) - reach * 0.25f
            drawRoundRect(
                color = Color.Black.copy(alpha = each),
                topLeft = Offset(-grow, -grow + lower),
                size = Size(size.width + 2 * grow, size.height + 2 * grow),
                cornerRadius = CornerRadius((radius + grow).coerceAtLeast(0f)),
            )
        }
    }
    layer(spread = 70.dp, drop = 34.dp, strength = 0.38f)
    layer(spread = 30.dp, drop = 16.dp, strength = 0.5f)
    layer(spread = 8.dp, drop = 3.dp, strength = 0.6f)
}

/** Moves its content up by [amount] and gives that space back to the layout, so what follows is not pushed down by it. */
fun Modifier.pullUp(amount: Dp): Modifier = layout { measurable, constraints ->
    val up = amount.roundToPx()
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height - up).coerceAtLeast(0)) { placeable.place(0, -up) }
}
