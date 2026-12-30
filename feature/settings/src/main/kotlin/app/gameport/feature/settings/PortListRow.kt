package app.gameport.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortListRefresh
import app.gameport.core.designsystem.component.GlassButton

/** The look for a newer list of community ports: going on, or what came of the last one asked for on this page. */
data class PortListUi(val running: Boolean = false, val result: PortListRefresh? = null)

/** Asks for the list of community ports right now, and says what came of it. */
@Composable
internal fun PortListRow(state: PortListUi, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_port_list), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.settings_port_list_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val failed = state.result is PortListRefresh.Failed
            portListText(state)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        }
        GlassButton(onClick = onRefresh, enabled = !state.running) {
            if (state.running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings_port_list_button))
        }
    }
}

@Composable
private fun portListText(state: PortListUi): String? = if (state.running) stringResource(R.string.settings_port_list_running) else when (val result = state.result) {
    is PortListRefresh.UpToDate -> pluralStringResource(R.plurals.settings_port_list_same, result.count, result.count)
    is PortListRefresh.Updated -> pluralStringResource(R.plurals.settings_port_list_updated, result.count, result.count) +
        (if (result.added > 0) " " + stringResource(R.string.settings_port_list_added, result.added) else "") +
        (if (result.removed > 0) " " + stringResource(R.string.settings_port_list_removed, result.removed) else "")
    is PortListRefresh.Failed -> stringResource(
        when (result.reason) {
            PortListRefresh.Reason.NO_ANSWER -> R.string.settings_port_list_no_answer
            PortListRefresh.Reason.NOT_A_LIST -> R.string.settings_port_list_not_a_list
            PortListRefresh.Reason.NOT_SAVED -> R.string.settings_port_list_not_saved
        },
    )
    PortListRefresh.NotDue, null -> null
}
