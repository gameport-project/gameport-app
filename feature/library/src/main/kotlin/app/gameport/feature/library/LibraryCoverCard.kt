package app.gameport.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.card.CardAction
import app.gameport.core.designsystem.component.card.CardColors
import app.gameport.core.designsystem.component.card.CardFoot
import app.gameport.core.designsystem.component.card.CardLine
import app.gameport.core.designsystem.component.card.CardProgress
import app.gameport.core.designsystem.component.card.CardShades
import app.gameport.core.designsystem.component.card.CardTag
import app.gameport.core.designsystem.component.card.GameCardFrame
import app.gameport.core.designsystem.component.card.VerdictMark
import app.gameport.core.model.AppKind
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.Game

/** A download, install, update or patch going on; [fraction] is null while nothing can be counted. */
internal class CardWork(val fraction: Float?)

/**
 * The cover of a game of the library: at rest, its picture, its name, what players say of it and whether it is a demo or a beta. Pointed at or focused, the name, a
 * rolling line ([lines], asked only then) and the buttons.
 */
@Composable
internal fun LibraryCoverCard(
    game: Game,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Staying pressed on the cover opens the menu of the game's actions. */
    onLongClick: (() -> Unit)? = null,
    compat: CompatLevel? = null,
    work: CardWork? = null,
    showName: Boolean = true,
    hoverFace: Boolean = true,
    actions: List<CardAction> = emptyList(),
    onHighlightChanged: (Boolean) -> Unit = {},
    lines: @Composable () -> List<CardLine> = { emptyList() },
) {
    val notFull = when (game.kind) {
        AppKind.DEMO -> stringResource(R.string.library_label_demo)
        AppKind.BETA -> stringResource(R.string.library_label_beta)
        AppKind.GAME -> null
    }
    GameCardFrame(
        art = game.capsuleArt,
        description = game.name,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        hoverFace = hoverFace,
        hasButtons = actions.isNotEmpty(),
        onHighlightChanged = onHighlightChanged,
    ) { frame ->
        val scale = frame.scale
        val corner = 8.dp * scale
        if (showName && !frame.open) Box(Modifier.fillMaxSize().background(CardShades.libraryRest))
        compat?.let { VerdictMark(it, Modifier.align(Alignment.TopStart).padding(corner), size = 26.dp * scale) }
        notFull?.let { CardTag(it, Modifier.align(Alignment.TopEnd).padding(corner), fill = CardColors.NewFill, height = 26.dp * scale, scale = scale) }
        CardFoot(frame, game.name, showName, if (frame.open) lines() else emptyList(), actions)
        if (work != null) CardProgress(work.fraction, Modifier.align(Alignment.BottomCenter))
    }
}
