package app.gameport.feature.ports

import app.gameport.core.designsystem.theme.Dimens
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.StoreItem
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.CoverGrid
import app.gameport.core.designsystem.component.CoverPillState
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.Overlay
import app.gameport.core.designsystem.component.fullRow
import app.gameport.core.designsystem.component.rememberCoverPill
import java.util.Locale

/** The covers of one tab, or what says why there is none, under [toolbar], which scrolls with them as in the library. */
@Composable
internal fun PortsGrid(
    ui: PortsUi,
    items: List<StoreItem>,
    state: LazyGridState,
    onOpenPort: (String, String?) -> Unit,
    onHighlight: (String) -> Unit,
    modifier: Modifier = Modifier,
    toolbar: @Composable () -> Unit,
) {
    val pill = rememberCoverPill()
    val columns = PHONE_COLUMNS.takeIf { LocalConfiguration.current.screenWidthDp < Dimens.CompactWidth.value }
    CoverGrid(ui.display, pill, state, modifier, overlay = { PortPill(pill, ui, items, onOpenPort) }, columns = columns) {
        fullRow("toolbar") { toolbar() }
        when {
            ui.loading -> fullRow("loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
            }
            items.isEmpty() -> fullRow("empty") {
                // A search, filters or a tab that leave nothing are told apart from a store with nothing in it.
                val noMatch = ui.total > 0
                EmptyState(stringResource(if (noMatch) R.string.ports_no_match else R.string.ports_empty), Modifier.padding(top = 24.dp), icon = if (noMatch) Icons.Filled.Search else Icons.Filled.GridView, iconSize = 28.dp)
            }
            else -> {
                fullRow("count") { Text(pluralStringResource(R.plurals.ports_count, items.size, items.size), style = MaterialTheme.typography.bodySmall) }
                items(items, key = { it.key }) { item -> PortCell(item, ui, pill, onOpenPort, onHighlight) }
                if (ui.leftOut > 0) {
                    fullRow("left-out") {
                        Text(stringResource(R.string.ports_left_out, ui.leftOut), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The cover of [item], as the grid and the rows both draw it. */
@Composable
internal fun PortCell(item: StoreItem, ui: PortsUi, pill: CoverPillState, onOpenPort: (String, String?) -> Unit, onHighlight: (String) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        PortCover(item, ui.display, pill, installed = ui.isHere(item), onHighlight = { onHighlight(item.key) }) { onOpenPort(item.entry.manifest.id, item.game?.sourceId) }
    }
}

/** The pill naming the highlighted cover among [items]. A port is started from its page, so the pill only opens it. */
@Composable
internal fun PortPill(pill: CoverPillState, ui: PortsUi, items: List<StoreItem>, onOpenPort: (String, String?) -> Unit) {
    if (!ui.display.heroBanner) return
    val item = items.firstOrNull { it.key == pill.activeId } ?: return
    pill.Overlay(item.key, coverName(item, Locale.getDefault().language), ui.display.pillSize, canPlay = false, onPlay = { onOpenPort(item.entry.manifest.id, item.game?.sourceId) })
}

internal fun coverName(item: StoreItem, language: String): String = item.game?.name?.inLanguage(language) ?: item.entry.manifest.name
