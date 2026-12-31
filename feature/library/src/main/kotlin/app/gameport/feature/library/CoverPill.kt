package app.gameport.feature.library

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
import app.gameport.core.designsystem.component.CoverState
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.Game
import app.gameport.core.model.PillSize
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The pill that names the highlighted game, drawn over the covers of a list and not inside a card, so a long name is never cut at the card's edge. */
@Stable
internal class CoverPillState(private val scope: CoroutineScope) {
    var origin by mutableStateOf(Offset.Zero)
    val positions = mutableStateMapOf<Int, Offset>()
    var activeId by mutableStateOf<Int?>(null)
        private set
    var held by mutableStateOf(false)
        private set
    private var hide: Job? = null

    fun activate(id: Int) {
        hide?.cancel()
        activeId = id
    }

    /** It stays while the card or the pill itself is pointed at or has the focus: a short delay lets the pointer travel from one to the other. */
    fun hideSoon(id: Int) {
        hide?.cancel()
        hide = scope.launch {
            delay(PILL_HIDE_DELAY_MS)
            if (!held && activeId == id) activeId = null
        }
    }

    fun hold(id: Int, value: Boolean) {
        held = value
        if (value) hide?.cancel() else hideSoon(id)
    }
}

@Composable
internal fun rememberCoverPill(): CoverPillState {
    val scope = rememberCoroutineScope()
    return remember { CoverPillState(scope) }
}

/** A cover of [game] with every mark the state gives it, tied to the pill of its list. */
@Composable
internal fun CoverCell(
    game: Game,
    state: LibraryUiState.Content,
    pill: CoverPillState,
    onGameClick: (Int) -> Unit,
    onMenu: (Game) -> Unit,
    onHighlight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val display = state.appearance
    DisposableEffect(game.appId) { onDispose { pill.positions.remove(game.appId) } }
    LibraryCoverCard(
        game = game,
        onClick = { onGameClick(game.appId) },
        onLongClick = { onMenu(game) },
        needsAttention = game.appId in state.attention,
        needsPatch = game.appId in state.patchToApply,
        hasQuestion = game.appId in state.questions,
        hasUpdate = game.appId in state.updatable,
        isUpdating = game.appId in state.updating,
        compat = state.compat[game.appId],
        state = coverState(game.appId, state),
        showTitle = display.coverTitles,
        favorite = game.appId in state.favoriteIds,
        hover = display.hoverAnimation,
        showPill = display.heroBanner,
        pillSize = display.pillSize,
        keepHighlighted = pill.held && pill.activeId == game.appId,
        onPositioned = { pill.positions[game.appId] = it },
        onHighlightChanged = { active ->
            if (active) {
                pill.activate(game.appId)
                onHighlight(game.appId)
            } else {
                pill.hideSoon(game.appId)
            }
        },
        modifier = modifier,
    )
}

/** The one thing the foot of a cover says: a download first, then what keeps the game from playing well, then whether it is here. */
internal fun coverState(appId: Int, state: LibraryUiState.Content): CoverState = when {
    appId in state.incompatibleIds -> CoverState.Incompatible
    state.downloading[appId] != null -> CoverState.Downloading(state.downloading.getValue(appId))
    appId in state.patchToApply -> CoverState.Patch
    appId in state.updatable -> CoverState.Update
    appId in state.installedIds -> CoverState.Installed
    else -> CoverState.NotInstalled
}

/** The pill over the highlighted cover, placed in the box whose origin [pill] knows. */
@Composable
internal fun CoverPillOverlay(pill: CoverPillState, games: List<Game>, state: LibraryUiState.Content, onPlay: (Game) -> Unit, onGameClick: (Int) -> Unit) {
    val display = state.appearance
    if (!display.heroBanner) return
    val shown = games.firstOrNull { it.appId == pill.activeId } ?: return
    val position = pill.positions[shown.appId] ?: return
    val installed = shown.appId in state.installedIds
    PlayPill(
        name = shown.name,
        size = display.pillSize,
        canPlay = installed,
        // Starting the game from the list, or its page when it is not installed.
        onPlay = { if (installed) onPlay(shown) else onGameClick(shown.appId) },
        onHeld = { pill.hold(shown.appId, it) },
        modifier = Modifier.offset { IntOffset((position.x - pill.origin.x).roundToInt(), (position.y - pill.origin.y).roundToInt()) },
    )
}

/** The room the zoom and the ring of a highlighted cover take past its edges, so nothing is cut or covers a title. */
internal fun overshootOf(coverWidth: Int): Dp = (coverWidth * 1.5f * ZOOM_OVERSHOOT + RING_ROOM_DP).dp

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
internal fun PlayPill(name: String, size: PillSize, canPlay: Boolean, onPlay: () -> Unit, onHeld: (Boolean) -> Unit, modifier: Modifier = Modifier) {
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
        if (canPlay) Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.library_play), tint = contentColor, modifier = Modifier.size(size.iconDp.dp))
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
