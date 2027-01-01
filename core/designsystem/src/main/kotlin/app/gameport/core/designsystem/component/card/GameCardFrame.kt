package app.gameport.core.designsystem.component.card

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.snap
import androidx.compose.ui.Alignment
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.ringFrame
import app.gameport.core.designsystem.theme.LocalHoverAnimation
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Art
import app.gameport.core.model.HoverAnimation
import kotlinx.coroutines.delay

/** What the face of a card is drawn from. */
class CardFrame(
    val highlighted: Boolean,
    /** The hover face is shown: the card stands out, the player wants the face, and the card is whole on screen or has the focus. */
    val open: Boolean,
    val width: Dp,
    /** The sizes of the mockup are multiplied by this. */
    val scale: Float,
    /** How much of the hover face is there: 1 as soon as the card opens, fading out once it closes. */
    val face: Float,
    /** The card or one of its buttons has the focus. */
    val focused: Boolean,
    /** Gives the focus to the card itself. */
    val refocus: () -> Unit,
    /** For the first button of the card: a gamepad goes down to it from the card and back up. */
    val firstButton: Modifier,
    val otherButton: Modifier,
)

private const val ART_ZOOM = 1.07f
private const val EXIT_MS = 220
private val REVEAL_ROOM = 8.dp
private const val MIN_SCALE = 0.85f
private const val MAX_SCALE = 1.2f

/**
 * A game as a picture that can be opened, with [content] drawn over it: the one base of the covers and banners. It stands out while pointed at or focused, with the
 * ring and the zoom the player chose. A card half out of a row shows its ring only until the pointer finds it whole; a gamepad scrolls it into view by itself.
 * The buttons drawn by [content] take [CardFrame.firstButton] and [CardFrame.otherButton]; [hasButtons] says whether there is one to go down to.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameCardFrame(
    art: Art,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    ratio: Float = 2f / 3f,
    designWidth: Dp = COVER_DESIGN_WIDTH,
    hoverFace: Boolean = true,
    hasButtons: Boolean = false,
    onHighlightChanged: (Boolean) -> Unit = {},
    /** The card stayed highlighted long enough to be worth asking the network about. */
    onDwell: () -> Unit = {},
    content: @Composable BoxScope.(CardFrame) -> Unit,
) {
    val hover = LocalHoverAnimation.current
    var focused by remember { mutableStateOf(false) }
    var whole by remember { mutableStateOf(true) }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val highlighted = focused || hovered
    val open = hoverFace && highlighted && (focused || whole)
    LaunchedEffect(highlighted) {
        onHighlightChanged(highlighted)
        if (highlighted) {
            delay(HIGHLIGHT_DWELL_MS)
            onDwell()
        }
    }
    val face by animateFloatAsState(if (open) 1f else 0f, if (open || hover == HoverAnimation.NONE) snap() else tween(EXIT_MS), label = "card face")
    val card = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    // A list runs under the system's bar: a card taken by the focus is scrolled clear of it, its buttons and ring included.
    val reveal = remember { BringIntoViewRequester() }
    var measured by remember { mutableStateOf(IntSize.Zero) }
    val bar = WindowInsets.safeDrawing.getBottom(LocalDensity.current)
    val room = with(LocalDensity.current) { REVEAL_ROOM.toPx() }
    LaunchedEffect(focused) {
        if (focused && measured != IntSize.Zero) {
            withFrameNanos { }
            reveal.bringIntoView(Rect(0f, -room, measured.width.toFloat(), measured.height + bar + room))
        }
    }

    BoxWithConstraints(
        modifier
            .bringIntoViewRequester(reveal)
            .onGloballyPositioned {
                measured = it.size
                val seen = it.boundsInWindow()
                whole = seen.width >= it.size.width - 2 && seen.height >= it.size.height - 2
            }
            .hoverable(source)
            .onFocusChanged { focused = it.hasFocus }
            .ringFrame(highlighted, hover)
            .aspectRatio(ratio),
    ) {
        val frame = CardFrame(
            highlighted, open, maxWidth, (maxWidth / designWidth).coerceIn(MIN_SCALE, MAX_SCALE),
            face = face, focused = focused, refocus = { runCatching { card.requestFocus() } },
            firstButton = Modifier.focusRequester(first).focusProperties { up = card; canFocus = open },
            otherButton = Modifier.focusProperties { up = card; canFocus = open },
        )
        val zoom by animateFloatAsState(if (open && hover == HoverAnimation.FULL) ART_ZOOM else 1f, tween(450), label = "cover picture")
        Box(
            Modifier.fillMaxSize().clip(Shapes.Cover)
                .focusRequester(card)
                .focusProperties { if (open && hasButtons) down = first }
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .semantics { contentDescription = description },
        ) {
            GameImage(art = art, contentDescription = null, modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom
                scaleY = zoom
            })
        }
        // Nothing here takes the pointer but the buttons: a press anywhere else reaches the picture under it.
        Box(Modifier.fillMaxSize().clip(Shapes.Cover)) { content(frame) }
    }
}

/**
 * The way the parts of the hover face come in: from [from] below and, for a button, from [fromScale] of its size, [delayMillis] after the card opens. Only a fade when
 * the hover animation is reduced, nothing when it is off. A part already there at rest ([open] false) stays as it is.
 */
@Composable
fun Modifier.rise(open: Boolean, delayMillis: Int = 0, from: Dp = 12.dp, fromScale: Float = 1f, damping: Float = 0.65f): Modifier {
    val hover = LocalHoverAnimation.current
    val progress = remember { Animatable(if (open && hover != HoverAnimation.NONE) 0f else 1f) }
    LaunchedEffect(open) {
        if (!open || hover == HoverAnimation.NONE) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            delay(delayMillis.toLong())
            progress.animateTo(1f, if (hover == HoverAnimation.FULL) spring(dampingRatio = damping, stiffness = 420f) else tween(220))
        }
    }
    return graphicsLayer {
        val at = progress.value
        alpha = at.coerceIn(0f, 1f)
        if (hover == HoverAnimation.FULL) {
            translationY = from.toPx() * (1f - at)
            val size = fromScale + (1f - fromScale) * at
            scaleX = size
            scaleY = size
        }
    }
}

/**
 * A part of the hover face: there as soon as the card opens, and leaving over [EXIT_MS] once it closes. [folds] makes what stands above it come down as it leaves.
 */
@Composable
fun CardFrame.Face(modifier: Modifier = Modifier, folds: Boolean = false, content: @Composable () -> Unit) {
    val hover = LocalHoverAnimation.current
    val exit = when {
        hover == HoverAnimation.NONE -> ExitTransition.None
        folds && hover == HoverAnimation.FULL -> fadeOut(tween(EXIT_MS)) + shrinkVertically(tween(EXIT_MS), shrinkTowards = Alignment.Top)
        else -> fadeOut(tween(EXIT_MS))
    }
    AnimatedVisibility(visible = open, modifier = modifier, enter = EnterTransition.None, exit = exit) { content() }
}
