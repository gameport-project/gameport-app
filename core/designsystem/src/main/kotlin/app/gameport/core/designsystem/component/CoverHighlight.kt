package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import app.gameport.core.designsystem.theme.LocalHoverAnimation
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.gameport.core.model.HoverAnimation

/**
 * A cover of a list and how it stands out while it is pointed at or focused: the zoom and the ring the player chose ([hover]), and [panel], which rises over its foot.
 * [cover] draws the card with the `frame` it is given; `highlighted` says whether the card stands out.
 */
@Composable
fun HighlightedCover(
    hover: HoverAnimation,
    modifier: Modifier = Modifier,
    panel: (@Composable () -> Unit)? = null,
    onHighlightChanged: (Boolean) -> Unit = {},
    cover: @Composable (frame: Modifier, highlighted: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // A VR controller ray or a mouse "hovers" without focusing, so both count as highlighting.
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val highlighted = focused || hovered
    LaunchedEffect(highlighted) { onHighlightChanged(highlighted) }

    // The ring and the zoom are of the whole, so the panel goes with the card.
    Box(modifier.hoverable(hoverSource).onFocusChanged { focused = it.hasFocus }.ringFrame(highlighted, hover)) {
        cover(Modifier, highlighted)
        if (panel != null) {
            Box(Modifier.matchParentSize().clip(Shapes.Cover), contentAlignment = Alignment.BottomCenter) {
                AnimatedVisibility(
                    highlighted,
                    enter = when (hover) {
                        HoverAnimation.FULL -> slideInVertically { it } + fadeIn()
                        HoverAnimation.REDUCED -> fadeIn()
                        HoverAnimation.NONE -> EnterTransition.None
                    },
                    exit = if (hover == HoverAnimation.NONE) ExitTransition.None else fadeOut(),
                ) { panel() }
            }
        }
    }
}

/**
 * The ring and the zoom of a card that stands out, the same for every card with a picture. Full: the card zooms and the ring drifts out around it. Reduced: no zoom, no drift,
 * the ring only fades in. None: the ring just appears.
 */
@Composable
private fun Modifier.ringFrame(highlighted: Boolean, hover: HoverAnimation, zoom: Float = FOCUS_SCALE): Modifier {
    val scale by animateFloatAsState(if (highlighted && hover == HoverAnimation.FULL) zoom else 1f, label = "cover focus")
    val ring by animateFloatAsState(
        if (highlighted) 1f else 0f,
        when (hover) {
            HoverAnimation.FULL -> spring(dampingRatio = 0.6f, stiffness = 300f)
            HoverAnimation.REDUCED -> tween(durationMillis = 150)
            HoverAnimation.NONE -> snap()
        },
        label = "cover ring",
    )
    val ringStart = if (hover == HoverAnimation.FULL) RING_GAP_START else RING_GAP
    val ringColor = MaterialTheme.colorScheme.primary
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.drawBehind {
        if (ring > 0.01f) {
            val stroke = RING_STROKE.toPx()
            val gap = (ringStart + (RING_GAP - ringStart) * ring).toPx()
            val inset = gap + stroke / 2
            drawRoundRect(
                color = ringColor.copy(alpha = ring.coerceIn(0f, 1f)),
                topLeft = Offset(-inset, -inset),
                size = Size(size.width + 2 * inset, size.height + 2 * inset),
                cornerRadius = CornerRadius(COVER_CORNER.toPx() + inset),
                style = Stroke(stroke),
            )
        }
    }
}

/**
 * The ring of the covers, pointed at or focused, on a card that is not one (a wide banner, a row): put it before the card clips itself to [app.gameport.core.designsystem.theme.Shapes.Cover].
 */
fun Modifier.coverRing(zoom: Float = FOCUS_SCALE): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    hoverable(source).onFocusChanged { focused = it.hasFocus }.ringFrame(focused || hovered, LocalHoverAnimation.current, zoom)
}

/** The room a list that clips its content keeps around cards wider than a cover, so that their ring and their zoom are not cut. */
val RING_ROOM = 10.dp

/** The room the zoom and the ring of a highlighted cover take past its edges, so nothing is cut or covers a title. */
fun overshootOf(coverWidth: Int): Dp = (coverWidth * 1.5f * ZOOM_OVERSHOOT + RING_ROOM_DP).dp

/** How much of its height a highlighted cover grows by, per side, and the room for the ring around it. */
private const val ZOOM_OVERSHOOT = 0.016f
private const val RING_ROOM_DP = 8f

private const val FOCUS_SCALE = 1.03f
val COVER_CORNER = 14.dp
private val RING_STROKE = 1.5.dp
private val RING_GAP = 2.5.dp
private val RING_GAP_START = 0.dp
