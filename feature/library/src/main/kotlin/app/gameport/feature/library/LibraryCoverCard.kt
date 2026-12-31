package app.gameport.feature.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AttentionBadge
import app.gameport.core.designsystem.component.CompatMark
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.CoverState
import app.gameport.core.designsystem.component.CoverStateMark
import app.gameport.core.designsystem.component.HeartMark
import app.gameport.core.designsystem.component.PatchBadge
import app.gameport.core.designsystem.component.QuestionBadge
import app.gameport.core.designsystem.component.UpdateBadge
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.AppKind
import app.gameport.core.model.Game
import app.gameport.core.model.HoverAnimation
import app.gameport.core.model.Ownership
import app.gameport.core.model.PillSize

/** The red of a starred game's heart. */
internal val FavoriteRed = Color(0xFFE53935)

/**
 * Portrait capsule with the title on a gradient, so games without artwork stay readable. When
 * [showPill] is on, room is kept above the cover for the pill that names the game while it is highlighted.
 */
/** The green of the update mark, which the spinner of an update that is going on shares. */
private val UpdateGreen = androidx.compose.ui.graphics.Color(0xFF66BB6A)

@Composable
internal fun LibraryCoverCard(
    game: Game,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Staying pressed on the cover opens the menu of the game's actions. */
    onLongClick: (() -> Unit)? = null,
    needsAttention: Boolean = false,
    needsPatch: Boolean = false,
    hasQuestion: Boolean = false,
    hasUpdate: Boolean = false,
    /** The update of the game is going on: a spinner stands in for the mark. */
    isUpdating: Boolean = false,
    /** What the players who use this kind of device say of the game, once enough of them did. */
    compat: app.gameport.core.model.CompatLevel? = null,
    /** Where the game stands on this device; null leaves the foot of the cover to what players say. */
    state: CoverState? = null,
    showTitle: Boolean = true,
    favorite: Boolean = false,
    hover: HoverAnimation = HoverAnimation.FULL,
    showPill: Boolean = false,
    pillSize: PillSize = PillSize.MEDIUM,
    /** The pill above this cover is being pointed at: the cover stays highlighted with it. */
    keepHighlighted: Boolean = false,
    /** Where the card is on screen, so the row can draw the pill above it ([onPositioned] gets the card's top-left corner). */
    onPositioned: (Offset) -> Unit = {},
    onHighlightChanged: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    // A VR controller ray or a mouse "hovers" without focusing, so both count as highlighting. The hover
    // area includes the pill above the cover, so pointing at the pill keeps it there.
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val pointedOrFocused = focused || hovered
    val highlighted = pointedOrFocused || keepHighlighted
    LaunchedEffect(pointedOrFocused) { onHighlightChanged(pointedOrFocused) }
    // Full: the cover zooms and the ring drifts out around it. Reduced: no zoom, no drift, the ring only fades in. None: the ring just appears.
    val scale by animateFloatAsState(if (highlighted && hover == HoverAnimation.FULL) FOCUS_SCALE else 1f, label = "cover focus")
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
    // The name moves to the pill while it is shown.
    val titleOnCover = showTitle && !(showPill && highlighted)

    Column(
        modifier
            .hoverable(hoverSource)
            .onFocusChanged { focused = it.hasFocus }
            .onGloballyPositioned { onPositioned(it.positionInRoot()) },
    ) {
        // The room above the cover is kept for the pill, which the list draws there (see CoverPillOverlay), free of this card's bounds.
        if (showPill) Spacer(Modifier.fillMaxWidth().height(pillSize.slotDp.dp))
        CoverCard(
            art = game.capsuleArt,
            name = if (titleOnCover) game.name else "",
            onClick = onClick,
            onLongClick = onLongClick,
            // Its own ring and zoom, set by the player, in place of the plain focus ring.
            frame = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .drawBehind {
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
                },
            topStart = {
                if (favorite) HeartMark()
                // What is not told at the foot of the cover: a problem other than a patch, a question, an update going on.
                StatusMarks(needsAttention && !needsPatch, false, hasQuestion, false, isUpdating)
            },
            topEnd = { Badges(game) },
            // Where the game stands at the left of the foot, what players say at the right.
            price = if (state != null || compat != null) {
                {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Box(Modifier.weight(1f)) { state?.let { CoverStateMark(it) } }
                        LikingMarks(false, compat)
                    }
                }
            } else {
                null
            },
        )
    }
}

/** The heart of a favourite and what the players say of the game. */
@Composable
internal fun LikingMarks(favorite: Boolean, compat: app.gameport.core.model.CompatLevel?, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        compat?.let { CompatMark(it, size = 18.dp, words = stringResource(cardWords(it))) }
        if (favorite) Icon(Icons.Filled.Favorite, contentDescription = null, tint = FavoriteRed, modifier = Modifier.size(18.dp))
    }
}

/** Small, so they do not hide the artwork: a wrench for a patch to apply, orange "!" for the rest that needs attention, blue "?" for a question, green for an update. */
@Composable
internal fun StatusMarks(needsAttention: Boolean, needsPatch: Boolean, hasQuestion: Boolean, hasUpdate: Boolean, isUpdating: Boolean, modifier: Modifier = Modifier) {
    if (!needsAttention && !needsPatch && !hasQuestion && !hasUpdate && !isUpdating) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (needsPatch) PatchBadge(size = 18.dp) else if (needsAttention) AttentionBadge(size = 18.dp)
        if (hasQuestion) QuestionBadge(size = 18.dp)
        if (hasUpdate) UpdateBadge(size = 18.dp)
        if (isUpdating) androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = UpdateGreen)
    }
}

@Composable
internal fun Badges(game: Game) {
    val kind = when {
        game.androidBuild?.isVr == true -> stringResource(R.string.library_kind_vr)
        game.ownership == Ownership.FAMILY_SHARED -> stringResource(R.string.library_family_shared)
        else -> null
    }
    // A demo or a beta says so, in blue: it is not the full game.
    val notFull = when (game.kind) {
        AppKind.DEMO -> stringResource(R.string.library_label_demo)
        AppKind.BETA -> stringResource(R.string.library_label_beta)
        AppKind.GAME -> null
    }
    kind?.let { CoverChip(it) }
    notFull?.let { CoverChip(it, accent = KindBlue) }
}

private const val FOCUS_SCALE = 1.03f
internal val COVER_CORNER = 14.dp
private val RING_STROKE = 1.5.dp
private val RING_GAP = 2.5.dp
private val RING_GAP_START = 0.dp

/** What the mark of a cover says to who cannot see it: the verdict, on this device. */
private fun cardWords(level: app.gameport.core.model.CompatLevel): Int = when (level) {
    app.gameport.core.model.CompatLevel.WORKS -> R.string.card_works
    app.gameport.core.model.CompatLevel.OFFLINE_ONLY -> R.string.card_offline_only
    app.gameport.core.model.CompatLevel.MIXED -> R.string.card_mixed
    app.gameport.core.model.CompatLevel.FAILS -> R.string.card_fails
}
