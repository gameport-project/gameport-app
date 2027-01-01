package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AttentionBadge
import app.gameport.core.designsystem.component.CompatMark
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.CoverState
import app.gameport.core.designsystem.component.CoverStateMark
import app.gameport.core.designsystem.component.HeartMark
import app.gameport.core.designsystem.component.HighlightedCover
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

/** The green of the update mark, which the spinner of an update that is going on shares. */
private val UpdateGreen = androidx.compose.ui.graphics.Color(0xFF66BB6A)

/**
 * Portrait capsule with the title on a gradient, so games without artwork stay readable. When
 * [showPill] is on, room is kept above the cover for the pill that names the game while it is highlighted.
 */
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
    HighlightedCover(hover, showPill, pillSize, modifier, keepHighlighted, onPositioned, onHighlightChanged) { frame, highlighted ->
        CoverCard(
            art = game.capsuleArt,
            // The name moves to the pill while it is shown.
            name = if (showTitle && !(showPill && highlighted)) game.name else "",
            onClick = onClick,
            onLongClick = onLongClick,
            frame = frame,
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

/** What the mark of a cover says to who cannot see it: the verdict, on this device. */
private fun cardWords(level: app.gameport.core.model.CompatLevel): Int = when (level) {
    app.gameport.core.model.CompatLevel.WORKS -> R.string.card_works
    app.gameport.core.model.CompatLevel.OFFLINE_ONLY -> R.string.card_offline_only
    app.gameport.core.model.CompatLevel.MIXED -> R.string.card_mixed
    app.gameport.core.model.CompatLevel.FAILS -> R.string.card_fails
}
