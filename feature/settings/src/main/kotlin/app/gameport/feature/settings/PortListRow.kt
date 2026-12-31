package app.gameport.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.PortListRefresh
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.Shapes

/** The look for a newer list of community ports: going on, or what came of the last one asked for on this page. */
data class PortListUi(val running: Boolean = false, val result: PortListRefresh? = null)

/** Asks for the list of community ports right now, and says what came of it. */
@Composable
internal fun PortListRow(state: PortListUi, onRefresh: () -> Unit) {
    val failed = state.result is PortListRefresh.Failed
    val answer = portListText(state)
    SettingCard(
        stringResource(R.string.settings_port_list), text = stringResource(R.string.settings_port_list_description), icon = Icons.Outlined.Power, controlWidth = 190.dp,
        control = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                PillButton(stringResource(R.string.settings_port_list_button), Icons.Filled.Refresh, onRefresh, Modifier, enabled = !state.running)
            }
        },
    ) {
        answer?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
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
