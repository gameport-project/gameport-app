package app.gameport.feature.settings

import app.gameport.core.designsystem.shell.PlainBackdrop
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.component.horizontalScrollWithFade
import app.gameport.core.designsystem.component.BackButton
import app.gameport.core.designsystem.component.MarkTitle
import app.gameport.core.designsystem.shell.LocalShellHeader
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.shell.HeaderBack
import app.gameport.core.designsystem.shell.TourHelpButton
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
    // The back arrow takes the place of the logo; without the header of the app (nothing registers it) the page has none to lose.
    val shell = LocalShellHeader.current
    if (shell) HeaderBack(onBack)
    PlainBackdrop()
    val content: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier.fillMaxHeight().tourTarget(TourIds.SETTINGS_PAGE).verticalScroll(pageScroll).padding(bottom = Dimens.PageBottom),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!shell) BackButton(onClick = onBack)
                MarkTitle(
                    selected.icon, stringResource(selected.title),
                    subtitle = selected.description?.let { stringResource(it) },
                    trailing = { CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) { TourHelpButton(TourKind.SETTINGS) } },
                )
            }
            page()
        }
    }
    val items: @Composable (Modifier) -> Unit = { modifier ->
        categories.forEach { entry -> CategoryItem(entry, entry == selected, modifier.tourTarget(tourIdOf(entry))) { onSelect(entry) } }
    }
    Scaffold { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = pageSide(maxWidth)
            val frame = Modifier.fillMaxSize().padding(start = side, end = side, top = CONTENT_TOP)
            if (maxWidth < Dimens.CompactWidth) {
                Column(frame, verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                    Row(Modifier.tourTarget(TourIds.SETTINGS_CATEGORIES).horizontalScrollWithFade(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(Modifier) }
                    content(Modifier.weight(1f).fillMaxWidth())
                }
            } else {
                val rail = if (maxWidth < WIDE_FROM) RAIL else RAIL_WIDE
                Row(frame, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    // Scrolls: with every category the list is taller than a headset screen, and the last ones were cut off.
                    Column(
                        Modifier.width(rail).padding(bottom = Dimens.PageBottom).tourTarget(TourIds.SETTINGS_CATEGORIES)
                            .glass(Shapes.Card).verticalScroll(rememberScrollState()).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) { items(Modifier.fillMaxWidth()) }
                    content(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CategoryItem(entry: Category, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val ink = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Row(
            modifier
                .focusRing(Shapes.Pill)
                .heightIn(min = 38.dp)
                .clip(Shapes.Pill)
                .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                .then(if (selected) Modifier.leadingEdge(accent) else Modifier)
                .selectable(selected, role = Role.Tab, onClick = onClick)
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(entry.icon, contentDescription = null, tint = ink, modifier = Modifier.size(17.dp))
            Text(stringResource(entry.title), color = ink, style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 0.sp))
        }
    }
}

/** The mark of the chosen category: a line of the accent that follows the left round of its pill, thin at both ends. */
private fun Modifier.leadingEdge(color: Color): Modifier = drawBehind {
    val round = CornerRadius(size.height / 2)
    val pill = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, round)) }
    val moved = Path().apply { addRoundRect(RoundRect(3.dp.toPx(), 0f, size.width + 3.dp.toPx(), size.height, round)) }
    drawPath(Path.combine(PathOperation.Difference, pill, moved), color)
}

private val CONTENT_TOP = 14.dp
private val RAIL = 220.dp
private val RAIL_WIDE = 250.dp
private val WIDE_FROM = 1000.dp
internal val CARD_GAP = 8.dp
