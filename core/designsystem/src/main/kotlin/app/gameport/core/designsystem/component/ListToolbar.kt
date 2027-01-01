package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Dimens

/**
 * What stands above the covers of a list page: the search and its [tools] on one line when the window has room, the search alone on its line otherwise; then [tabs], with
 * how many are listed ([count]). [header] comes first, such as the progress of a scan.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    count: String,
    searchModifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    tabs: (@Composable () -> Unit)? = null,
    tools: @Composable () -> Unit,
) {
    val wide = LocalConfiguration.current.screenWidthDp >= ONE_LINE_WIDTH
    val search: @Composable (Modifier) -> Unit = { modifier -> GlassSearchField(query, onQueryChange, placeholder, modifier.then(searchModifier)) }
    // A page that counts under its own tabs gives no count here.
    val counted: @Composable (Modifier) -> Unit = { modifier -> if (count.isNotEmpty()) Text(count, modifier, style = MaterialTheme.typography.bodySmall) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        header?.invoke()
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                search(Modifier.weight(1f))
                tools()
            }
            tabs?.invoke()
            counted(Modifier)
        } else {
            search(Modifier.fillMaxWidth())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                tools()
                counted(Modifier.padding(start = 4.dp))
            }
            tabs?.invoke()
        }
    }
}

/** The button of the filters. The number of filters narrowing the list sits on it, so a filter left on is never a mystery. A phone has room for its icon alone. */
@Composable
fun FiltersButton(label: String, activeCount: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        if (LocalConfiguration.current.screenWidthDp < Dimens.CompactWidth.value) CircleButton(Icons.Filled.FilterList, label, onClick, size = TOOL_HEIGHT)
        else PillButton(label, Icons.Filled.FilterList, onClick = onClick, height = TOOL_HEIGHT)
        CountBadge(activeCount, Modifier.align(Alignment.TopEnd))
    }
}

/** The height of the search field, which the tools beside it share. */
val TOOL_HEIGHT = 44.dp

/** From this width the search and all its tools share a line without the search being squeezed. */
private const val ONE_LINE_WIDTH = 700
