package app.gameport.feature.game

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CollapsibleCard
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.theme.NotificationOrange
import app.gameport.core.model.PcSaves

/** The advanced options of the saves: a line the width of the page, that unfolds, like the notes of an update. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PcCard(
    pc: PcSaves,
    viewing: Boolean,
    open: Boolean,
    busy: PcBusy?,
    failed: PcBusy?,
    onToggleOpen: () -> Unit,
    onShowChanged: (Boolean) -> Unit,
    onUseChanged: (Boolean) -> Unit,
    onLinkChanged: (Boolean) -> Unit,
    onRestore: () -> Unit,
    cleared: Int?,
    onClear: () -> Unit,
) {
    val now = System.currentTimeMillis()
    CollapsibleCard(
        stringResource(R.string.saves_advanced),
        open,
        onToggleOpen,
        summary = {
                // Said while the options are folded, until the player chose to use the PC saves: without them the game starts with no save for a
                // player who has played on a PC.
                if (!pc.usePc) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = NotificationOrange, modifier = Modifier.size(16.dp))
                        Text(
                            stringResource(if (pc.hasFiles) R.string.saves_pc_detected_recoverable else R.string.saves_pc_detected),
                            color = NotificationOrange,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                // What is turned on stays readable while the options are folded.
                if (pc.usePc) {
                    Text(
                        stringResource(if (pc.sendPc) R.string.saves_pc_linked else R.string.saves_pc_active),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
        },
    ) {
                Text(stringResource(R.string.saves_pc_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (pc.hasFiles) R.string.saves_pc_description else R.string.saves_pc_none),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                SwitchRow(stringResource(R.string.saves_pc_show), viewing, onShowChanged, text = stringResource(R.string.saves_pc_show_description))
                SwitchRow(
                    stringResource(R.string.saves_pc_use), pc.usePc, onUseChanged,
                    text = stringResource(R.string.saves_pc_use_description), enabled = busy == null && (pc.hasFiles || pc.usePc),
                )
                // Writing to the Windows saves goes with using them: a start that does not read them first could overwrite what the PC has done.
                SwitchRow(
                    stringResource(R.string.saves_pc_link), pc.sendPc, onLinkChanged,
                    text = stringResource(R.string.saves_pc_link_description), enabled = busy == null && pc.usePc,
                )
                busy?.let {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            stringResource(
                                when (it) {
                                    PcBusy.LINKING -> R.string.saves_pc_working_link
                                    PcBusy.RESTORING -> R.string.saves_pc_working_restore
                                    PcBusy.CLEARING -> R.string.saves_clear_working
                                },
                            ),
                        )
                    }
                }
                failed?.let {
                    Text(
                        stringResource(
                            when (it) {
                                PcBusy.LINKING -> R.string.saves_pc_failed_link
                                PcBusy.RESTORING -> R.string.saves_pc_failed_restore
                                PcBusy.CLEARING -> R.string.saves_clear_failed
                            },
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (pc.backupMillis > 0) {
                    Text(
                        stringResource(
                            R.string.saves_pc_backup,
                            DateUtils.getRelativeTimeSpanString(pc.backupMillis, now, DateUtils.MINUTE_IN_MILLIS).toString(),
                            pc.backupFiles,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    PillButton(stringResource(R.string.saves_pc_restore), Icons.Filled.Restore, onRestore, enabled = busy == null)
                }
                // Starting again from Steam on this device, for a test or a clean start: nothing is removed from Steam.
                Text(stringResource(R.string.saves_clear_local), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.saves_clear_local_description), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                // Red: it moves the saves of this device away. Nothing is removed from Steam.
                PillButton(stringResource(R.string.saves_clear_local), Icons.Filled.Delete, onClear, kind = ButtonKind.DESTRUCTIVE, enabled = busy == null)
                cleared?.let { Text(stringResource(R.string.saves_clear_done, it), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    }
}
