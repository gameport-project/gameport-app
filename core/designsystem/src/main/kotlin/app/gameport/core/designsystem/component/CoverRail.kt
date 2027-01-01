package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.model.DisplaySettings

/**
 * A titled row of covers. [header] is given the modifier its title takes, [cell] draws one cover [width] wide. [leading] comes before the covers.
 */
@Composable
fun <T> CoverRail(
    display: DisplaySettings,
    items: List<T>,
    key: (T) -> Any,
    side: Dp,
    width: Dp,
    header: @Composable (Modifier) -> Unit,
    cell: @Composable (T) -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val overshoot = overshootOf(width.value.toInt())
    Column(modifier) {
        header(Modifier)
        LazyRow(
            contentPadding = PaddingValues(start = side, end = side, top = overshoot, bottom = overshoot),
            horizontalArrangement = Arrangement.spacedBy(display.coverSpacing.dp.dp),
        ) {
            if (leading != null) item(key = "leading") { leading() }
            items(items, key = key) { cell(it) }
        }
    }
}
