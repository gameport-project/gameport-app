package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortFilters
import app.gameport.core.designsystem.component.CountBadge
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SearchToolbar
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes

/** What stands above the covers: the guest's [title] when given, the search with the filters, and the platforms. */
@Composable
internal fun PortsHeader(
    ui: PortsUi,
    onQuery: (String) -> Unit,
    onChange: (PortFilters) -> Unit,
    onTogglePlatform: (String) -> Unit,
    onFilters: () -> Unit,
    title: (@Composable () -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
        title?.invoke()
        SearchToolbar(ui.filters.query, onQuery, stringResource(R.string.ports_search_hint)) {
            // The number of filters on the button, so a filter left on is never a mystery.
            Box {
                PillButton(stringResource(R.string.ports_filters), Icons.Filled.FilterList, onFilters, Modifier.focusRing(Shapes.Pill), height = TOUCH)
                CountBadge(ui.filters.activeCount, Modifier.align(Alignment.TopEnd))
            }
        }
        // The platforms the files come from, one tap each: the first thing to know about a port.
        if (ui.platforms.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                item {
                    FilterChip(stringResource(R.string.ports_all), ui.filters.platforms.isEmpty(), PortColors.Source, Color.White) {
                        onChange(ui.filters.copy(platforms = emptySet()))
                    }
                }
                items(ui.platforms) { platform ->
                    FilterChip(platformName(platform), platform in ui.filters.platforms, sourceColor(platform)) { onTogglePlatform(platform) }
                }
            }
        }
    }
}

/** One choice of a filter: tinted in [color] when it is on, its words in [color], or in [offColor] while it is off. */
@Composable
internal fun FilterChip(label: String, on: Boolean, color: Color, offColor: Color = color, onClick: () -> Unit) {
    GlassChip(
        label,
        modifier = Modifier.heightIn(min = TOUCH).focusRing(Shapes.Pill),
        onClick = onClick,
        accent = if (on) color else null,
        contentColor = if (on) color else offColor,
    )
}
