package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.theme.Dimens

/** Under this height of the window, what stands above the covers is drawn closer to them. */
private val SHORT_WINDOW_HEIGHT = 700.dp

private val GRID_GAP = 16.dp
private val ROW_GAP = 36.dp

/** The covers, or what says why there is none, under [header], which stays in place. */
@Composable
internal fun PortsGrid(ui: PortsUi, onOpenPort: (String, String?) -> Unit, padding: PaddingValues, header: @Composable () -> Unit) {
    val short = windowSize().height < SHORT_WINDOW_HEIGHT
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val compact = maxWidth < Dimens.CompactWidth
        val side = if (compact) Dimens.PageSideCompact else Dimens.PageSide
        Column(Modifier.fillMaxSize().padding(start = side, end = side, top = Dimens.PageTop)) {
            Box(Modifier.padding(bottom = if (short) 8.dp else GRID_GAP * 2 - Dimens.BlockGap)) { header() }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(if (compact) 150.dp else 160.dp),
                // The same margin under the covers as above the page.
                contentPadding = PaddingValues(bottom = Dimens.PageBottom),
                horizontalArrangement = Arrangement.spacedBy(if (compact) Dimens.BlockGap else GRID_GAP),
                verticalArrangement = Arrangement.spacedBy(if (short) GRID_GAP else ROW_GAP),
            ) {
                when {
                    ui.loading -> fullRow("loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
                    }
                    ui.shown.isEmpty() -> fullRow("empty") {
                        EmptyState(stringResource(if (ui.total == 0) R.string.ports_empty else R.string.ports_no_match))
                    }
                    else -> {
                        items(ui.shown, key = { it.key }) { item ->
                            val id = item.entry.manifest.id
                            PortCover(item, ready = item.key in ui.ready, installed = id in ui.installed) { onOpenPort(id, item.game?.sourceId) }
                        }
                        if (ui.leftOut > 0) {
                            fullRow("left-out") {
                                Text(stringResource(R.string.ports_left_out, ui.leftOut), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.fullRow(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
