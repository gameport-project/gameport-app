package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import app.gameport.core.model.DisplaySettings
import kotlin.math.roundToInt

/** A card before the covers, [share] times as wide as one of them when there is the room. [content] is told the width of a cover and its own. */
class RailLead(val share: Float, val content: @Composable (coverWidth: Dp, width: Dp) -> Unit)

/**
 * A titled row of covers. [header] is given the modifier its title takes, [cell] draws one cover, about [width] wide: it is made a little wider or narrower so that
 * a whole number of covers fills the row, none cut at its edge. [lead] comes before the covers and takes up what is left over, so covers stay alike from row to row.
 */
@Composable
fun <T> CoverRail(
    display: DisplaySettings,
    items: List<T>,
    key: (T) -> Any,
    side: Dp,
    width: Dp,
    header: @Composable (Modifier) -> Unit,
    cell: @Composable (item: T, width: Dp) -> Unit,
    modifier: Modifier = Modifier,
    lead: RailLead? = null,
) {
    BoxWithConstraints(modifier) {
        val gap = display.coverSpacing.dp.dp
        val room = maxWidth - side * 2
        val cover = fittedCover(room, width, gap)
        val overshoot = overshootOf(cover.value.toInt())
        Column {
            header(Modifier)
            LazyRow(
                // The row ends right after the ring of the last whole cover, so the next one does not peek in the margin.
                modifier = Modifier.padding(end = (side - overshoot).coerceAtLeast(0.dp)),
                contentPadding = PaddingValues(start = side, end = overshoot, top = overshoot, bottom = overshoot),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                if (lead != null) item(key = "leading") { lead.content(cover, leadWidth(room, cover, gap, lead.share)) }
                items(items, key = key) { cell(it, cover) }
            }
        }
    }
}

/** The width closest to [wanted] that lets a whole number of covers fill [room]. */
private fun fittedCover(room: Dp, wanted: Dp, gap: Dp): Dp {
    val count = ((room + gap) / (wanted + gap)).roundToInt().coerceAtLeast(1)
    return (room - gap * (count - 1)) / count
}

/** The width of the card before the covers: near [share] covers, ending where a whole number of covers can follow. Too narrow for one, the next cover only shows. */
private fun leadWidth(room: Dp, cover: Dp, gap: Dp, share: Float): Dp {
    val natural = cover * share
    if (natural + gap + cover > room) return minOf(natural, room - NEXT_COVER_PEEK)
    val after = ((room - natural) / (cover + gap)).roundToInt().coerceAtLeast(1)
    return room - (cover + gap) * after
}

/** How much of the cover after the leading card stays in sight where no whole one fits. */
private val NEXT_COVER_PEEK = 44.dp
