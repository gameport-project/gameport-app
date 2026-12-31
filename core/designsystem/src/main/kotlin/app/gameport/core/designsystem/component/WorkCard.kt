@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.gameport.core.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.GlassBorderStrong
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/**
 * One thing being installed, or installed: its cover, what it is and where it stands, and what can be done with it. With a [panel], work going on is shown in an outlined area under
 * the cover, its actions at the foot of it. Without one, the actions stand at the far end, or under the words on a narrow card.
 */
@Composable
fun WorkCard(
    cover: @Composable () -> Unit,
    info: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    panel: (@Composable ColumnScope.() -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    BoxWithConstraints(modifier.fillMaxWidth().glass(Shapes.Card).padding(12.dp)) {
        val compact = maxWidth < Dimens.CompactWidth
        val actionsWidth = maxWidth * ACTIONS_SHARE
        val head: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = if (compact) Alignment.Top else Alignment.CenterVertically) {
                cover()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), content = info)
                if (!compact && panel == null) {
                    FlowRow(Modifier.widthIn(max = actionsWidth), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { actions() }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            head()
            // A panel that brings its own outline and buttons.
            below?.invoke()
            if (panel != null) {
                Column(Modifier.fillMaxWidth().border(1.dp, GlassBorderStrong, Shapes.Row).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    panel()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { actions() }
                }
            } else if (compact) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { actions() }
            }
        }
    }
}

/** The most of a wide card its actions take before they wrap, so the name keeps its room. */
private const val ACTIONS_SHARE = 0.6f
