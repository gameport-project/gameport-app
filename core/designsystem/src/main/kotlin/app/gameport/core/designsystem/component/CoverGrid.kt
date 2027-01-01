package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.layout.coverWidthFor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.pageSide
import app.gameport.core.model.DisplaySettings

/**
 * The covers of a list page, at the size and spacing the player chose, with what stands above them in the same scroll. [overlay] draws the pill of the highlighted cover
 * over the grid.
 */
@Composable
fun CoverGrid(
    display: DisplaySettings,
    pill: CoverPillState,
    state: LazyGridState,
    modifier: Modifier = Modifier,
    overlay: @Composable () -> Unit = {},
    /** A set number of columns, instead of as many as the player's size of cover gives. */
    columns: Int? = null,
    content: LazyGridScope.() -> Unit,
) {
    val side = pageSide(LocalConfiguration.current.screenWidthDp.dp)
    val cover = coverWidthFor(display.coverSize.dp)
    // With the pill, each cell already keeps empty room above its cover: a highlighted cover and its ring grow into it.
    val gap = if (display.heroBanner) PILL_ROW_GAP else maxOf(display.coverSpacing.dp.dp, overshootOf(cover.value.toInt()))
    Box(modifier.fillMaxSize().clipToBounds().onGloballyPositioned { pill.origin = it.positionInRoot() }) {
        LazyVerticalGrid(
            columns = columns?.let { GridCells.Fixed(it) } ?: GridCells.Adaptive(cover),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = side, end = side, top = Dimens.PageTop, bottom = Dimens.PageBottom),
            horizontalArrangement = Arrangement.spacedBy(display.coverSpacing.dp.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
        overlay()
    }
}

/** A line of the grid across all its columns. */
fun LazyGridScope.fullRow(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

private val PILL_ROW_GAP = 2.dp
