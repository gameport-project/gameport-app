package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The search of a list page with what narrows and orders it at its right ([tools]). [searchModifier] is for the anchor of a tour. */
@Composable
fun SearchToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    searchModifier: Modifier = Modifier,
    tools: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassSearchField(value = query, onValueChange = onQueryChange, placeholder = placeholder, modifier = searchModifier.weight(1f))
        tools()
    }
}
