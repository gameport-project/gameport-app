package app.gameport.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.gameport.core.designsystem.component.CoverPillState
import app.gameport.core.designsystem.component.CoverState
import app.gameport.core.designsystem.component.Overlay
import app.gameport.core.designsystem.component.Track
import app.gameport.core.designsystem.component.highlight
import app.gameport.core.model.Game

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
    pill.Track(game.appId)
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
            pill.highlight(game.appId, active)
            if (active) onHighlight(game.appId)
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
    val installed = shown.appId in state.installedIds
    // Starting the game from the list, or its page when it is not installed.
    pill.Overlay(shown.appId, shown.name, display.pillSize, canPlay = installed, onPlay = { if (installed) onPlay(shown) else onGameClick(shown.appId) })
}
