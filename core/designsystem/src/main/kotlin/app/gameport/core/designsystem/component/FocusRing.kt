package app.gameport.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp

private val RING = 2.dp

/**
 * An outline while a gamepad or a keyboard is on a control. Put it before what makes the control clickable. It has two lines, the accent at the edge and, inside it, the
 * colour that reads on the accent, so it also shows on a control filled with the accent. Nothing is drawn outside the control, where a list would clip it.
 */
fun Modifier.focusRing(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val inner = MaterialTheme.colorScheme.onPrimary
    onFocusChanged { focused = it.hasFocus }.drawWithContent {
        drawContent()
        if (focused) {
            val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithContent)) }
            // Half of each stroke falls outside the clip: what is left is one line of accent and one of its contrast.
            clipPath(outline) {
                drawPath(outline, inner, style = Stroke(RING.toPx() * 4))
                drawPath(outline, accent, style = Stroke(RING.toPx() * 2))
            }
        }
    }
}
