package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.gameport.core.designsystem.layout.pullUp
import app.gameport.core.model.DisplaySettings

/**
 * A titled row of covers, with the pill of the highlighted one over it. [header] is given the modifier its title takes, [cell] draws one cover [width] wide, [overlay] the pill.
 * [leading] comes before the covers.
 */
@Composable
fun <T> CoverRail(
    display: DisplaySettings,
    items: List<T>,
    key: (T) -> Any,
    side: Dp,
    width: Dp,
    header: @Composable (Modifier) -> Unit,
    cell: @Composable (T, CoverPillState, Modifier) -> Unit,
    overlay: @Composable (CoverPillState) -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val overshoot = overshootOf(width.value.toInt())
    val pill = rememberCoverPill()
    Box(modifier.onGloballyPositioned { pill.origin = it.positionInRoot() }) {
        Column {
            // Above the row, so its link is pressed even where the room kept for the pill runs under it.
            header(Modifier.zIndex(1f))
            LazyRow(
                // The room for the pill reaches up beside the title, as the pill does when it shows.
                modifier = if (display.heroBanner) Modifier.pullUp((display.pillSize.slotDp - PILL_OVER_TITLE).coerceAtLeast(0).dp) else Modifier,
                // With the pill, the room above the covers is the pill's own.
                contentPadding = PaddingValues(start = side, end = side, top = if (display.heroBanner) 0.dp else overshoot, bottom = overshoot),
                horizontalArrangement = Arrangement.spacedBy(display.coverSpacing.dp.dp),
            ) {
                if (leading != null) item(key = "leading") { leading() }
                items(items, key = key) { cell(it, pill, Modifier) }
            }
        }
        overlay(pill)
    }
}

/** How much of the pill's room stays between the title and the covers. */
private const val PILL_OVER_TITLE = 6
