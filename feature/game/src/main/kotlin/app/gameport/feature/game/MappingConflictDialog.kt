package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.PillButton

/** A link that would move controls already chosen for: it is added to them, replaces them, or nothing changes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MappingConflictDialog(onAdd: () -> Unit, onReplace: () -> Unit, onDismiss: () -> Unit, text: @Composable () -> Unit) {
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.controllers_conflict_title)) },
        text = text,
        // The three answers in one group, on as many lines as the window needs.
        confirmButton = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(R.string.game_settings_cancel), Icons.Filled.Close, onDismiss)
                PillButton(stringResource(R.string.controllers_conflict_add), Icons.Filled.Add, onAdd)
                PillButton(stringResource(R.string.controllers_conflict_replace), Icons.Filled.Check, onReplace)
            }
        },
    )
}
