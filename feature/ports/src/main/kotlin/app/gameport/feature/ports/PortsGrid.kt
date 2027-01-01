package app.gameport.feature.ports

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

/** The covers, or what says why there is none, under [toolbar], which scrolls with them as in the library. */
@Composable
internal fun PortsGrid(
    ui: PortsUi,
    state: LazyGridState,
    onOpenPort: (String, String?) -> Unit,
    onHighlight: (String) -> Unit,
    modifier: Modifier = Modifier,
    toolbar: @Composable () -> Unit,
) {
    val pill = rememberCoverPill()
    val open = { item: StoreItem -> onOpenPort(item.entry.manifest.id, item.game?.sourceId) }
    CoverGrid(ui.display, pill, state, modifier, overlay = { PortPill(pill, ui, open) }) {
        fullRow("toolbar") { toolbar() }
        when {
            ui.loading -> fullRow("loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
            }
            ui.shown.isEmpty() -> fullRow("empty") {
                // A search or filters that leave nothing are told apart from a store with nothing in it.
                val noMatch = ui.total > 0
                EmptyState(stringResource(if (noMatch) R.string.ports_no_match else R.string.ports_empty), Modifier.padding(top = 24.dp), icon = if (noMatch) Icons.Filled.Search else Icons.Filled.GridView, iconSize = 28.dp)
            }
            else -> {
                items(ui.shown, key = { it.key }) { item ->
                    val id = item.entry.manifest.id
                    PortCover(item, ui.display, pill, ready = item.key in ui.ready, installed = id in ui.installed, onHighlight = { onHighlight(item.key) }) { open(item) }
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

/** The pill naming the highlighted cover. A port is started from its page, so the pill only opens it. */
@Composable
private fun PortPill(pill: CoverPillState, ui: PortsUi, onOpen: (StoreItem) -> Unit) {
    if (!ui.display.heroBanner) return
    val item = ui.shown.firstOrNull { it.key == pill.activeId } ?: return
    pill.Overlay(item.key, coverName(item, Locale.getDefault().language), ui.display.pillSize, canPlay = false, onPlay = { onOpen(item) })
}

internal fun coverName(item: StoreItem, language: String): String = item.game?.name?.inLanguage(language) ?: item.entry.manifest.name
