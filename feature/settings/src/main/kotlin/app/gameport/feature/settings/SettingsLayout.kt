package app.gameport.feature.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.horizontalScrollWithFade
import app.gameport.core.designsystem.component.MarkTitle
import app.gameport.core.designsystem.component.PageHeader
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.designsystem.theme.pageSide
import app.gameport.core.model.TourKind

/**
 * The frame of the settings: the categories on the left and the chosen page on the right, under its title. A narrow window has the categories in a row above the page.
 */
@Composable
internal fun SettingsLayout(
    categories: List<Category>,
    selected: Category,
    onSelect: (Category) -> Unit,
    onBack: () -> Unit,
    pageScroll: ScrollState,
    page: @Composable ColumnScope.() -> Unit,
) {
    val header: @Composable () -> Unit = { PageHeader(stringResource(R.string.settings_title), onBack, tour = TourKind.SETTINGS) }
    val content: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier.fillMaxHeight().tourTarget(TourIds.SETTINGS_PAGE).verticalScroll(pageScroll).padding(bottom = Dimens.PageBottom),
            verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
        ) {
            MarkTitle(selected.icon, stringResource(selected.title))
            page()
        }
    }
    val items: @Composable (Modifier) -> Unit = { modifier ->
        categories.forEach { entry -> CategoryItem(entry, entry == selected, modifier.tourTarget(tourIdOf(entry))) { onSelect(entry) } }
    }
    Scaffold { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = pageSide(maxWidth)
            val frame = Modifier.fillMaxSize().padding(start = side, end = side, top = Dimens.PageTop)
            if (maxWidth < Dimens.CompactWidth) {
                Column(frame, verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                    header()
                    Row(Modifier.tourTarget(TourIds.SETTINGS_CATEGORIES).horizontalScrollWithFade(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(Modifier) }
                    content(Modifier.weight(1f).fillMaxWidth())
                }
            } else {
                val rail = if (maxWidth < WIDE_FROM) RAIL else RAIL_WIDE
                Row(frame, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.width(rail).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                        header()
                        // Scrolls: with every category the list is taller than a headset screen, and the last ones were cut off.
                        Column(
                            Modifier.weight(1f, fill = false).padding(bottom = Dimens.PageBottom).fillMaxWidth().tourTarget(TourIds.SETTINGS_CATEGORIES)
                                .glass(Shapes.Card).verticalScroll(rememberScrollState()).padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) { items(Modifier.fillMaxWidth()) }
                    }
                    content(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CategoryItem(entry: Category, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .focusRing(Shapes.Pill)
            .heightIn(min = 48.dp)
            .clip(Shapes.Pill)
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), Shapes.Pill) else Modifier)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(entry.icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(entry.title), style = MaterialTheme.typography.titleSmall)
    }
}

private val RAIL = 220.dp
private val RAIL_WIDE = 260.dp
private val WIDE_FROM = 1000.dp
