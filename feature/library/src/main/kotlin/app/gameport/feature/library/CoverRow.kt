package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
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
    val overshoot = overshootOf(display.coverSize.dp)
    val pill = rememberCoverPill()
    Box(modifier.onGloballyPositioned { pill.origin = it.positionInRoot() }) {
        Column {
            SectionHeader(title, Modifier.padding(horizontal = side).padding(bottom = 4.dp), icon = icon, trailing = trailing)
            LazyRow(
                // With the pill, the room above the covers is the pill's own.
                contentPadding = PaddingValues(start = side, end = side, top = if (display.heroBanner) 0.dp else overshoot, bottom = overshoot),
                horizontalArrangement = Arrangement.spacedBy(display.coverSpacing.dp.dp),
            ) {
                if (leading != null) item(key = "leading") { leading() }
                items(games, key = { it.appId }) { game ->
                    CoverCell(game, state, pill, onGameClick, onMenu, onHighlight, Modifier.width(display.coverSize.dp.dp))
                }
            }
        }
        CoverPillOverlay(pill, games, state, onPlay, onGameClick)
    }
}
