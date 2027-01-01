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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.pageSide
import app.gameport.core.model.DisplaySettings

/**
 * The covers of a list page, at the size and spacing the player chose, with the lines that scroll with them.
 */
@Composable
fun CoverGrid(
    display: DisplaySettings,
    state: LazyGridState,
    modifier: Modifier = Modifier,
    /** A set number of columns, instead of as many as the player's size of cover gives. */
    columns: Int? = null,
    /** What is kept above the first line: less under a fixed header. */
    top: Dp = Dimens.PageTop,
    content: LazyGridScope.() -> Unit,
) {
    val side = pageSide(LocalConfiguration.current.screenWidthDp.dp)
    val cover = coverWidthFor(display.coverSize.dp)
    val gap = maxOf(display.coverSpacing.dp.dp, overshootOf(cover.value.toInt()))
    Box(modifier.fillMaxSize().clipToBounds()) {
        LazyVerticalGrid(
            columns = columns?.let { GridCells.Fixed(it) } ?: GridCells.Adaptive(cover),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = side, end = side, top = top, bottom = Dimens.PageBottom),
            horizontalArrangement = Arrangement.spacedBy(display.coverSpacing.dp.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
    }
}

/** A line of the grid across all its columns. */
fun LazyGridScope.fullRow(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
