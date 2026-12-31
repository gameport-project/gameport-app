package app.gameport.core.designsystem.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.PageHeader
import app.gameport.core.designsystem.shell.TourHelpButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.TourKind

/**
 * A page under another one: its header and, under it, its content, between the margins of the width of the window. On a phone held upright the [action] of the page and its help
 * button take a line of their own, so that neither the title nor they are squeezed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubPage(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    mark: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tour: TourKind? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val compact = windowSize().compact
    Scaffold(modifier) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = if (compact) Dimens.PageSideCompact else Dimens.PageSide)) {
            if (compact) {
                PageHeader(onBack, title, subtitle, mark = mark)
                if (action != null || tour != null) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(bottom = Dimens.PageTop),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        action?.invoke()
                        if (tour != null) TourHelpButton(tour)
                    }
                }
            } else {
                PageHeader(onBack, title, subtitle, tour = tour, action = action, mark = mark)
            }
            content()
        }
    }
}

/** What scrolls under the header of a [SubPage], with a bottom margin like the top one. */
@Composable
fun ColumnScope.PageColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Dimens.PageBottom),
        verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
        content = content,
    )
}

/** The mark of a page in its header: its icon on a small square of glass. */
@Composable
fun PageMark(icon: ImageVector, tint: Color = Color.Unspecified) {
    Box(Modifier.size(44.dp).glass(Shapes.Row), Alignment.Center) {
        Icon(icon, contentDescription = null, tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint, modifier = Modifier.size(24.dp))
    }
}
