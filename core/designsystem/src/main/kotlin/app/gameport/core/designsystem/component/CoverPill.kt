package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.PillSize
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The pill that names the highlighted game, drawn over the covers of a list and not inside a card, so a long name is never cut at the card's edge. */
@Stable
class CoverPillState(private val scope: CoroutineScope) {
    var origin by mutableStateOf(Offset.Zero)
    val positions = mutableStateMapOf<Any, Offset>()
    var activeId by mutableStateOf<Any?>(null)
        private set
    var held by mutableStateOf(false)
        private set
    private var hide: Job? = null

    fun activate(id: Any) {
        hide?.cancel()
        activeId = id
    }

    /** It stays while the card or the pill itself is pointed at or has the focus: a short delay lets the pointer travel from one to the other. */
    fun hideSoon(id: Any) {
        hide?.cancel()
        hide = scope.launch {
            delay(PILL_HIDE_DELAY_MS)
            if (!held && activeId == id) activeId = null
        }
    }

    fun hold(id: Any, value: Boolean) {
        held = value
        if (value) hide?.cancel() else hideSoon(id)
    }
}

@Composable
fun rememberCoverPill(): CoverPillState {
    val scope = rememberCoroutineScope()
    return remember { CoverPillState(scope) }
}

/** Forgets where the cover [id] stood once it leaves the list. */
@Composable
fun CoverPillState.Track(id: Any) {
    DisposableEffect(id) { onDispose { positions.remove(id) } }
}

/** A cover reports being highlighted or not, which shows or hides the pill over it. */
fun CoverPillState.highlight(id: Any, active: Boolean) {
    if (active) activate(id) else hideSoon(id)
}

/** The pill over the highlighted cover [id], placed in the box whose origin this state knows. */
@Composable
fun CoverPillState.Overlay(id: Any, name: String, size: PillSize, canPlay: Boolean, onPlay: () -> Unit) {
    val position = positions[id] ?: return
    PlayPill(
        name = name,
        size = size,
        canPlay = canPlay,
        onPlay = onPlay,
        onHeld = { hold(id, it) },
        modifier = Modifier.offset { IntOffset((position.x - origin.x).roundToInt(), (position.y - origin.y).roundToInt()) },
    )
}

/** The room the zoom and the ring of a highlighted cover take past its edges, so nothing is cut or covers a title. */
fun overshootOf(coverWidth: Int): Dp = (coverWidth * 1.5f * ZOOM_OVERSHOOT + RING_ROOM_DP).dp

/** How long the pill stays after the pointer leaves the cover, for the trip to the pill. */
private const val PILL_HIDE_DELAY_MS = 180L

/** How much of its height a highlighted cover grows by, per side, and the room for the ring around it. */
private const val ZOOM_OVERSHOOT = 0.016f
private const val RING_ROOM_DP = 8f

/**
 * The game's name above its cover, with a play icon when the game can be started from here. It is drawn by
 * the row, over the covers, so a name longer than the cover simply carries on to the right. [onHeld] says
 * whether it is being pointed at or has the focus, which keeps it (and its cover) shown.
 */
@Composable
fun PlayPill(name: String, size: PillSize, canPlay: Boolean, onPlay: () -> Unit, onHeld: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    val source = remember { MutableInteractionSource() }
    val pointed by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(pointed, focused) { onHeld(pointed || focused) }
    Row(
        modifier
            .hoverable(source)
            .onFocusChanged { focused = it.isFocused }
            .then(if (pointed) Modifier.clip(shape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)) else Modifier.glass(shape))
            .clickable(onClick = onPlay)
            .padding(start = 10.dp, end = 12.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val contentColor = if (pointed) MaterialTheme.colorScheme.onPrimary else Color.White
        if (canPlay) Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.cover_play), tint = contentColor, modifier = Modifier.size(size.iconDp.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = size.textSp.sp),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(start = if (canPlay) 4.dp else 2.dp),
        )
    }
}
