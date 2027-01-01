package app.gameport.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import app.gameport.core.model.HoverAnimation
import app.gameport.core.model.PillSize

/**
 * A cover of a list and how it stands out while it is pointed at or focused: the zoom and the ring the player chose ([hover]), and, when [showPill] is on, the room kept
 * above it for the pill that names it. [cover] draws the card with the `frame` it is given; `highlighted` says whether the name has moved to the pill.
 */
@Composable
fun HighlightedCover(
    hover: HoverAnimation,
    showPill: Boolean,
    pillSize: PillSize,
    modifier: Modifier = Modifier,
    /** The pill above this cover is being pointed at: the cover stays highlighted with it. */
    keepHighlighted: Boolean = false,
    /** Where the card is on screen, so the list can draw the pill above it ([onPositioned] gets the card's top-left corner). */
    onPositioned: (Offset) -> Unit = {},
    onHighlightChanged: (Boolean) -> Unit = {},
    cover: @Composable (frame: Modifier, highlighted: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // A VR controller ray or a mouse "hovers" without focusing, so both count as highlighting. The hover
    // area includes the pill above the cover, so pointing at the pill keeps it there.
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val pointedOrFocused = focused || hovered
    val highlighted = pointedOrFocused || keepHighlighted
    LaunchedEffect(pointedOrFocused) { onHighlightChanged(pointedOrFocused) }
    val frame = Modifier.ringFrame(highlighted, hover)

    Column(
        modifier
            .hoverable(hoverSource)
            .onFocusChanged { focused = it.hasFocus }
            .onGloballyPositioned { onPositioned(it.positionInRoot()) },
    ) {
        // The room above the cover is kept for the pill, which the list draws there (see CoverPillOverlay), free of this card's bounds.
        if (showPill) Spacer(Modifier.fillMaxWidth().height(pillSize.slotDp.dp))
        cover(frame, highlighted)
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

private const val FOCUS_SCALE = 1.03f
val COVER_CORNER = 14.dp
private val RING_STROKE = 1.5.dp
private val RING_GAP = 2.5.dp
private val RING_GAP_START = 0.dp
