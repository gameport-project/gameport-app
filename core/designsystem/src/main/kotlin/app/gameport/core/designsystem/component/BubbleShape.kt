package app.gameport.core.designsystem.component

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The height of the arrow of a [BubbleShape], taken from the top of what it outlines. */
val BubbleArrowHeight = 11.dp

private val ARROW_WIDTH = 22.dp
private val CORNER = 22.dp

/**
 * A window with a small arrow on its top edge, [arrowOffset] from its right edge (the left one when [arrowOnLeft]) to the arrow's tip, as one outline: the edge is drawn once, all
 * around, so nothing separates the arrow from the window. The arrow stays on the straight part of the edge, never on a rounded corner.
 */
class BubbleShape(private val arrowOffset: Dp, private val arrowOnLeft: Boolean = false) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { CORNER.toPx() }
        val aw = with(density) { ARROW_WIDTH.toPx() }
        val top = with(density) { BubbleArrowHeight.toPx() }
        val offset = with(density) { arrowOffset.toPx() }
        val edge = r + aw / 2f
        val centre = (if (arrowOnLeft) offset else size.width - offset).coerceIn(edge, maxOf(edge, size.width - edge))
        val path = Path().apply {
            moveTo(r, top)
            lineTo(centre - aw / 2f, top)
            lineTo(centre, 0f)
            lineTo(centre + aw / 2f, top)
            lineTo(size.width - r, top)
            arcTo(Rect(size.width - 2 * r, top, size.width, top + 2 * r), -90f, 90f, false)
            lineTo(size.width, size.height - r)
            arcTo(Rect(size.width - 2 * r, size.height - 2 * r, size.width, size.height), 0f, 90f, false)
            lineTo(r, size.height)
            arcTo(Rect(0f, size.height - 2 * r, 2 * r, size.height), 90f, 90f, false)
            lineTo(0f, top + r)
            arcTo(Rect(0f, top, 2 * r, top + 2 * r), 180f, 90f, false)
            close()
        }
        return Outline.Generic(path)
    }
}
