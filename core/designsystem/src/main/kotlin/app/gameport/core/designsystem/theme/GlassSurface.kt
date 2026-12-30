package app.gameport.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp




private val CardBase = Color(0xFF12121C)
private val ControlBase = Color(0xFF101018)

private fun solidity(transparency: Int) = 1f - transparency.coerceIn(0, 100) / 100f

/** The two layers of a card: a dark one, then a white veil over it. */
fun glassCardLayers(transparency: Int): Pair<Color, Color> = solidity(transparency).let {
    CardBase.copy(alpha = 0.32f * it) to Color.White.copy(alpha = 0.01f + 0.14f * it)
}

/** The fill of a control standing alone. */
fun glassControlFill(transparency: Int): Color = ControlBase.copy(alpha = 0.02f + 0.96f * solidity(transparency))

/** The dark veil of a window, over the gradient the player chose. */
fun glassWindowVeil(transparency: Int): Color = CardBase.copy(alpha = 0.03f + 0.96f * solidity(transparency))

fun Modifier.glass(shape: Shape): Modifier = composed {
    val (dark, veil) = glassCardLayers(LocalGlassTransparency.current)
    clip(shape).background(dark).background(veil).border(1.dp, GlassBorder, shape)
}

/** The glass of a card that informs: a faint blue tint and a fine blue outline, never used for a card that asks for a choice. */
fun Modifier.infoGlass(shape: Shape): Modifier = glass(shape).background(KindBlue.copy(alpha = 0.07f), shape).border(1.dp, KindBlue.copy(alpha = 0.35f), shape)

/** The glass of a control: round header buttons, navigation, secondary buttons over a picture. */
fun Modifier.controlGlass(shape: Shape): Modifier = composed {
    clip(shape).background(glassControlFill(LocalGlassTransparency.current)).border(1.dp, GlassBorderStrong, shape)
}

/** The surface of every window over a page: the background the player chose, under the glass veil. */
fun Modifier.windowGlass(shape: Shape): Modifier = composed {
    val colors = LocalBackdropColors.current.toList()
    clip(shape).background(Brush.linearGradient(colors)).background(glassWindowVeil(LocalGlassTransparency.current)).border(1.dp, GlassBorderStrong, shape)
}

@Composable
fun glassTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = GlassFill,
    unfocusedContainerColor = GlassFill,
    focusedBorderColor = Color.White.copy(alpha = 0.40f),
    unfocusedBorderColor = GlassBorder,
    focusedPlaceholderColor = Color.White.copy(alpha = 0.60f),
    unfocusedPlaceholderColor = Color.White.copy(alpha = 0.60f),
    cursorColor = Color.White,
)
