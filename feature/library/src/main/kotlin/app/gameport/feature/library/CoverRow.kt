package app.gameport.feature.library

import app.gameport.core.designsystem.layout.coverWidthFor
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CoverRail
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.model.Game

/** A titled row of covers. [leading] comes before them, such as the large card of the game played last. */
@Composable
internal fun CoverRow(
    title: String,
    icon: ImageVector,
    games: List<Game>,
    state: LibraryUiState.Content,
    onGameClick: (Int) -> Unit,
    onPlay: (Game) -> Unit,
    onMenu: (Game) -> Unit,
    onHighlight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val display = state.appearance
    val side = pageSide()
    val width = coverWidthFor(display.coverSize.dp)
    CoverRail(
        display, games, key = { it.appId }, side = side, width = width,
        header = { SectionHeader(title, it.padding(horizontal = side).padding(bottom = TITLE_GAP), icon = icon, trailing = trailing, caps = false) },
        cell = { game, pill, _ -> CoverCell(game, state, pill, onGameClick, onMenu, onHighlight, Modifier.width(width)) },
        overlay = { pill -> CoverPillOverlay(pill, games, state, onPlay, onGameClick) },
        modifier = modifier,
        leading = leading,
    )
}

/** The room between a title and its covers, beside what the covers keep for their highlight. */
private val TITLE_GAP = 10.dp
