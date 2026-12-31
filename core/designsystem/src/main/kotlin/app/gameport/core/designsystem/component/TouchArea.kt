package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A round control is drawn at the size it is given while the room kept around it is that of a finger. [content] gets the modifier that keeps that room, to be applied before the
 * size of the control. Without it Material draws the glass of a button 48 dp wide in a slot of 36 or 40, and neighbours touch or overlap.
 */
@Composable
internal fun WithTouchArea(content: @Composable (Modifier) -> Unit) {
    val set = LocalMinimumInteractiveComponentSize.current
    val room = if (set == Dp.Unspecified) 0.dp else set
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        content(Modifier.sizeIn(minWidth = room, minHeight = room).wrapContentSize())
    }
}
