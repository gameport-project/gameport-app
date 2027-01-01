package app.gameport.feature.ports

import app.gameport.core.designsystem.component.card.platformName
import app.gameport.core.designsystem.layout.coverWidthFor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.StoreItem
import app.gameport.core.designsystem.component.CoverRail
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.SectionLink
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.pageSide

/** One row of the "all" tab: what it is called, what "see all" opens, and its colour. */
private class PortRow(val id: String, val title: String, val items: List<StoreItem>)

/** The "all" tab: rows that scroll sideways, under [toolbar], which scrolls away with them. A row with nothing in it is not shown. */
@Composable
internal fun PortsRows(
    ui: PortsUi,
    state: LazyListState,
    onOpenPort: (String, String?) -> Unit,
    onSeeAll: (String) -> Unit,
    onHighlight: (String) -> Unit,
    onPlay: (StoreItem) -> Unit,
    modifier: Modifier = Modifier,
    toolbar: @Composable () -> Unit,
) {
    val consoles = ui.consoles.map { PortRow(it, consoleName(it), ui.itemsOf(it)) }.filter { it.items.size >= CONSOLE_ROW_FROM }.take(CONSOLE_ROWS)
    val all = listOf(
            PortRow(PortTab.INSTALLED, stringResource(R.string.ports_filter_installed), ui.itemsOf(PortTab.INSTALLED)),
            PortRow(PortTab.STEAM, stringResource(R.string.ports_row_steam), ui.itemsOf(PortTab.STEAM)),
            PortRow(PortTab.FREE, stringResource(R.string.ports_row_free), ui.itemsOf(PortTab.FREE)),
    ) + consoles + PortRow(PortTab.EMULATORS, stringResource(R.string.ports_tab_emulators), ui.itemsOf(PortTab.EMULATORS))
    // The colour goes by the place of the row, shown or not, so that it does not change when the one above is empty.
    val rows = all.withIndex().filter { it.value.items.isNotEmpty() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val side = pageSide(maxWidth)
        val width = coverWidth(ui, maxWidth, side)
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(top = Dimens.PageTop, bottom = Dimens.PageBottom)) {
            item("toolbar") { Box(Modifier.padding(horizontal = side).padding(bottom = 8.dp)) { toolbar() } }
            items(rows, key = { it.value.id }) { (place, row) ->
                val colour = ROW_COLOURS[place % ROW_COLOURS.size]
                CoverRail(
                    ui.display, row.items.take(ROW_MAX), key = { it.key }, side = side, width = width,
                    header = {
                        SectionHeader(
                            row.title, it.padding(horizontal = side).padding(top = 8.dp, bottom = 8.dp), icon = Icons.Outlined.GridView, color = colour,
                            count = row.items.size.toString(), countBeside = true, rule = true,
                            trailing = { SectionLink(stringResource(R.string.ports_see_all), { onSeeAll(row.id) }, color = colour) },
                        )
                    },
                    cell = { item, fitted -> PortCell(item, ui, onOpenPort, onHighlight, onPlay, Modifier.width(fitted)) },
                )
            }
            if (ui.leftOut > 0) item("left-out") {
                Text(stringResource(R.string.ports_left_out, ui.leftOut), Modifier.fillMaxWidth().padding(horizontal = side), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A phone shows three covers across; elsewhere the player's size is kept. */
@Composable
private fun coverWidth(ui: PortsUi, width: Dp, side: Dp): Dp =
    if (width < Dimens.CompactWidth) (width - side * 2 - ui.display.coverSpacing.dp.dp * (PHONE_COLUMNS - 1)) / PHONE_COLUMNS else coverWidthFor(ui.display.coverSize.dp)

@Composable
internal fun consoleName(id: String): String = if (id == PortTab.PC) stringResource(app.gameport.core.designsystem.R.string.platform_pc_other) else platformName(id)

internal const val PHONE_COLUMNS = 3
private const val ROW_MAX = 14
private const val CONSOLE_ROWS = 5
private const val CONSOLE_ROW_FROM = 4
private val ROW_COLOURS = listOf(
    Color(0xFF8DF0A0), Color(0xFF6CC0FF), Color(0xFFFFD43B), Color(0xFF4FD8C4), Color(0xFFB98CFF),
    Color(0xFFFF9E6B), Color(0xFF4FD8C4), Color(0xFFB98CFF), Color(0xFFFF8AC2),
)
