package app.gameport.core.designsystem.component

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.HorizontalDivider
import app.gameport.core.designsystem.shell.ShellWindow
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A window of the app (filters, menu) with a title, a close button, its groups and buttons at the bottom that share its width; the title and the buttons stay, the groups scroll. It is a [ShellWindow]: the same place and
 * glass as every other window.
 */
@Composable
fun SidePanel(
    open: Boolean,
    title: String,
    closeLabel: String,
    onClose: () -> Unit,
    buttons: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ShellWindow(
        open,
        onClose,
        header = { WindowHeader(title, closeLabel, onClose) },
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = buttons)
            }
        },
        content = content,
    )
}

/** A titled group of a panel: the title in the accent colour, then what it holds. */
@Composable
fun PanelGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

/** A [PanelGroup] of choices side by side, going to the next line when they do not fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PanelChoices(title: String, content: @Composable () -> Unit) {
    PanelGroup(title) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}
