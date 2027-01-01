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
import androidx.compose.ui.zIndex
import app.gameport.core.designsystem.layout.pullUp
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.overshootOf
import app.gameport.core.designsystem.component.rememberCoverPill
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
            // Above the row, so its link is pressed even where the room kept for the pill runs under it.
            SectionHeader(title, Modifier.zIndex(1f).padding(horizontal = side).padding(bottom = TITLE_GAP), icon = icon, trailing = trailing, caps = false)
            LazyRow(
                // The room for the pill reaches up beside the title, as the pill does when it shows.
                modifier = if (display.heroBanner) Modifier.pullUp((display.pillSize.slotDp - PILL_OVER_TITLE).coerceAtLeast(0).dp) else Modifier,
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

/** How much of the pill's room stays between the title and the covers. */
private const val PILL_OVER_TITLE = 6

/** The room between a title and its covers, beside what the covers keep for their highlight. */
private val TITLE_GAP = 10.dp
