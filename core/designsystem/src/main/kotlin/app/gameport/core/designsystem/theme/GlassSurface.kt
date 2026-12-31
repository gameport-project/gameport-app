package app.gameport.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

private val CardBase = Color(0xFF12121C)
private val ControlBase = Color(0xFF101018)

/** What lies behind the cards and the controls of a page (the picture and its veil). Null where there is nothing to blur. */
val LocalBackdropHaze = staticCompositionLocalOf<HazeState?> { null }

/** What lies behind a window opened over a page: the whole page. Null in a dialog of its own, which cannot blur what is under it. */
val LocalWindowHaze = staticCompositionLocalOf<HazeState?> { null }

private fun solidity(transparency: Int) = 1f - transparency.coerceIn(0, 100) / 100f

/** The two layers of a card: a dark one, then a white veil over it. */
fun glassCardLayers(transparency: Int): Pair<Color, Color> = solidity(transparency).let {
    CardBase.copy(alpha = 0.32f * it) to Color.White.copy(alpha = 0.01f + 0.14f * it)
}

/** The fill of a control standing alone. */
fun glassControlFill(transparency: Int): Color = ControlBase.copy(alpha = 0.02f + 0.96f * solidity(transparency))

/** The dark veil of a window. */
fun glassWindowVeil(transparency: Int): Color = CardBase.copy(alpha = 0.03f + 0.96f * solidity(transparency))

/** How much what lies behind a card or a control is blurred. */
fun glassBlurRadius(transparency: Int): Dp = (3f + 42f * solidity(transparency)).dp

private val WindowBlur = 44.dp

/** A real blur of [state] under this element, from Android 12; below it the translucent fill alone stands for the glass. */
private fun Modifier.frost(state: HazeState?, radius: Dp, base: Color): Modifier =
    if (state == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        this
    } else {
        hazeEffect(state, HazeStyle(backgroundColor = base, tint = HazeTint(Color.Transparent), blurRadius = radius, noiseFactor = 0f)) {
            inputScale = HazeInputScale.Auto
        }
    }

/** The blur of a card or a control, for a surface that paints its own fill (a Material button). */
fun Modifier.glassBlur(shape: Shape): Modifier = composed {
    clip(shape).frost(LocalBackdropHaze.current, glassBlurRadius(LocalGlassTransparency.current), LocalBackdropColors.current.first)
}

fun Modifier.glass(shape: Shape): Modifier = composed {
    val (dark, veil) = glassCardLayers(LocalGlassTransparency.current)
    glassBlur(shape).background(dark).background(veil).border(1.dp, GlassBorder, shape)
}

/** The glass of a card that informs: a faint blue tint and a fine blue outline, never used for a card that asks for a choice. */
fun Modifier.infoGlass(shape: Shape): Modifier = glass(shape).background(KindBlue.copy(alpha = 0.07f), shape).border(1.dp, KindBlue.copy(alpha = 0.35f), shape)

/** The glass of a control: round header buttons, navigation, secondary buttons over a picture. */
fun Modifier.controlGlass(shape: Shape): Modifier = composed {
    glassBlur(shape).background(glassControlFill(LocalGlassTransparency.current)).border(1.dp, GlassBorderStrong, shape)
}

/** The surface of every window over a page. Where the page cannot be blurred (a dialog of its own), the colours of the player stand under the veil so the words stay readable. */
fun Modifier.windowGlass(shape: Shape): Modifier = composed {
    val haze = LocalWindowHaze.current
    val colors = LocalBackdropColors.current
    val under = if (haze != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.frost(haze, WindowBlur, colors.first) else Modifier.background(Brush.linearGradient(colors.toList()))
    clip(shape).then(under).background(glassWindowVeil(LocalGlassTransparency.current)).border(1.dp, GlassBorderStrong, shape)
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
