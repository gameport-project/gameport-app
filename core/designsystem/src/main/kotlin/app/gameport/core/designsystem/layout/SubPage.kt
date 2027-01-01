package app.gameport.core.designsystem.layout

import androidx.compose.foundation.layout.Box
import app.gameport.core.designsystem.component.AppBackdrop
import app.gameport.core.designsystem.shell.LocalShellHeader
import app.gameport.core.designsystem.shell.LocalShellState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.PageHeader
import app.gameport.core.designsystem.shell.TourHelpButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.designsystem.theme.pageSide
import app.gameport.core.model.TourKind

/** A page under another one: its [PageHeader] and, under it, its content, between the margins of the width of the window. */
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
    val side = pageSide(windowSize().width)
    Box(modifier) {
        // A page that takes the whole window (a page of Steam) has no header of the app, so no picture from it: it draws the one of the page it came from.
        if (!LocalShellHeader.current) AppBackdrop(LocalShellState.current?.art)
        Scaffold { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = side)) {
                PageHeader(title, onBack, subtitle = subtitle, tour = tour, action = action, mark = mark)
                content()
            }
        }
    }
}

/** What scrolls under the header of a [SubPage], with a bottom margin like the top one. */
@Composable
fun ColumnScope.PageColumn(modifier: Modifier = Modifier, gap: Dp = Dimens.BlockGap, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Dimens.PageBottom),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}
