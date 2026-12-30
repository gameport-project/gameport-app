package app.gameport.core.designsystem.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens

/**
 * The skeleton of the page of a game and of the page of a port: cover, title, pills, facts, then the main action beside the messages of the page, then the sections. On a narrow
 * window everything is one column, in that order. The tools of the page go in the header, not here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailPage(
    title: String,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    pills: @Composable () -> Unit = {},
    facts: @Composable ColumnScope.() -> Unit = {},
    action: @Composable () -> Unit = {},
    notices: @Composable () -> Unit = {},
    sections: @Composable ColumnScope.() -> Unit = {},
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = maxWidth < Dimens.CompactWidth
        val side = if (compact) Dimens.PageSideCompact else Dimens.PageSide
        val coverColumn = if (maxWidth < 1000.dp) 220.dp else 260.dp
        val heading: @Composable ColumnScope.() -> Unit = {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { pills() }
            facts()
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = side, vertical = Dimens.PageTop),
            verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
        ) {
            if (compact) {
                Box(Modifier.fillMaxWidth(), Alignment.Center) { cover() }
                heading()
                action()
                notices()
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Box(Modifier.width(coverColumn)) { cover() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = heading)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(coverColumn)) { action() }
                    Box(Modifier.weight(1f)) { notices() }
                }
            }
            sections()
        }
    }
}
