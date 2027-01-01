package app.gameport.whatsnew

import androidx.compose.material.icons.filled.BugReport
import app.gameport.core.designsystem.component.WindowButtonHeight
import app.gameport.core.designsystem.component.WindowPadding
import app.gameport.core.designsystem.component.WindowWidth
import app.gameport.core.designsystem.component.SymptomChips
import app.gameport.core.designsystem.component.TiledDialogTitle
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.filled.Refresh
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.feature.game.ReportStepBar
import app.gameport.core.sync.PrepareResult
import app.gameport.core.sync.ReportStep
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.R
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.ReachedPicker
import app.gameport.core.designsystem.component.SharedDialogButtons
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Reached
import app.gameport.core.model.Symptom
import app.gameport.core.sync.ReportDescription
import app.gameport.core.sync.ReportStatus
import app.gameport.core.sync.state
import kotlinx.coroutines.flow.map

/** After "works, but not the controls": the report goes by itself, the window says so and closes once it is done. Nothing to fill in. */
@Composable
private fun AutomaticReportDialog(state: ReportFollowUp, step: ReportStep?, onClose: (String, Set<Symptom>, Reached?) -> Unit) {
    androidx.compose.runtime.LaunchedEffect(state.delivered) {
        if (state.delivered) {
            kotlinx.coroutines.delay(2_000L)
            onClose("", emptySet(), null)
        }
    }
    BackdropDialog(
        onDismissRequest = {},
        title = { TiledDialogTitle(Icons.Filled.BugReport, stringResource(R.string.report_title)) },
        minWidth = WindowWidth,
        maxWidth = WindowWidth,
        padding = WindowPadding,
        text = {
            if (state.status == ReportStatus.SENT) app.gameport.core.designsystem.component.ReportSentMark()
            else if (state.status == null) ReportStepBar(step, sending = true)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        when (state.status) {
                            // Without a status yet the bar above stands in this place.
                            null, ReportStatus.SENT -> R.string.report_status_sent
                            ReportStatus.WAITING -> R.string.report_status_waiting
                            ReportStatus.OFF -> R.string.report_status_off
                            ReportStatus.REFUSED -> R.string.report_status_refused
                            ReportStatus.UNAVAILABLE -> R.string.report_status_unavailable
                        },
                    ),
                )
            }
        },
    )
}

/** After "it did not work": the report that goes with the answer, what became of it, and the two ways to take it by hand. Closed by its button only. */
@Composable
internal fun ReportFollowUpDialog(state: ReportFollowUp, step: ReportStep?, onRetry: () -> Unit, discordName: String, onDiscordName: (String) -> Unit, plan: app.gameport.core.model.LibraryChoice.Pick?, onLibraries: (Boolean) -> Unit, onDownload: (String, Set<Symptom>, Reached?) -> Unit, onSend: (String, Set<Symptom>, Reached?) -> Unit, onClose: (String, Set<Symptom>, Reached?) -> Unit) {
    if (state.automatic) {
        AutomaticReportDialog(state, step, onClose)
        return
    }
    // What the player writes goes in the report, in their own words: the files show how the game ran, not what was seen.
    var description by rememberSaveable { mutableStateOf("") }
    // The Discord name is kept as it is typed, so the answer that leaves when the window closes carries it; it is filled in from the last time, and never asked again.
    var discord by rememberSaveable { mutableStateOf(discordName) }
    // What was ticked as going wrong goes in the report as fixed codes, which the project can count.
    var codes by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val symptoms = Symptom.parse(codes)
    // How far the game got, in one tap: asked when the game did not work (for a game that works offline only, the answer is known), and needed before the report can go or be saved.
    var reachedCode by rememberSaveable { mutableStateOf<String?>(null) }
    val reached = if (state.offlineOnly) null else Reached.parse(reachedCode)
    val reachedMissing = !state.offlineOnly && reached == null
    // The libraries go when the box is ticked, and a Discord name is then required: without one, nothing is sent.
    val libraries = state.withLibraries && plan?.included?.isNotEmpty() == true
    val nameMissing = libraries && app.gameport.core.model.DiscordName.clean(discord).isEmpty()
    val written = ReportDescription.of(description) != null || symptoms.isNotEmpty() || libraries || reached != null
    val ready = state.ready || (state.status != null && state.status != ReportStatus.UNAVAILABLE)
    // The report is sent by itself when the window opens; only a send the player asked for closes the window, once the project has it (with the description, if one was written).
    var sentByHand by rememberSaveable { mutableStateOf(false) }
    val sentNow = sentByHand && !state.busy && state.status == ReportStatus.SENT && (!written || state.describedAndSent)
    androidx.compose.runtime.LaunchedEffect(sentByHand, state.busy, state.status, state.describedAndSent) {
        if (sentNow) {
            kotlinx.coroutines.delay(1_500L)
            onClose(description, symptoms, reached)
        }
    }
    // There is no Close button: the window ends by itself once the report has been saved on the device. A failure stays on screen, with another try.
    androidx.compose.runtime.LaunchedEffect(state.savedName, state.busy) {
        if (state.savedName != null && !state.busy) {
            kotlinx.coroutines.delay(2_000L)
            onClose(description, symptoms, reached)
        }
    }
    // What holds the two buttons back is written in the log, so a button left grey can be explained afterwards.
    androidx.compose.runtime.LaunchedEffect(state.appId, ready, state.busy, state.status, reachedMissing, nameMissing) {
        android.util.Log.i("GPReport", "${state.appId}: report window: ready=$ready busy=${state.busy} status=${state.status} reachedMissing=$reachedMissing nameMissing=$nameMissing")
    }
    val saving = state.busy && !state.sending
    val working = step != null || state.sending || (!state.ready && state.status == null)
    BackdropDialog(
        // A tap outside the window, or "back", is the way out for a player who wants neither: what was due goes, as it did with the Close button.
        onDismissRequest = { onClose(description, symptoms, reached) },
        maxHeight = dialogMaxHeight(),
        title = { TiledDialogTitle(Icons.Filled.BugReport, stringResource(R.string.report_title)) },
        minWidth = WindowWidth,
        maxWidth = WindowWidth,
        padding = WindowPadding,
        text = {
            if (sentNow) app.gameport.core.designsystem.component.ReportSentMark() else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(if (state.offlineOnly) R.string.report_intro_offline else R.string.report_intro))
                if (state.shortRun) Text(stringResource(R.string.report_short_run), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                val (message, color) = when (state.status) {
                    null -> (if (state.ready) R.string.report_status_ready else R.string.report_status_working) to MaterialTheme.colorScheme.onSurfaceVariant
                    ReportStatus.SENT -> R.string.report_status_sent to OkGreen
                    ReportStatus.WAITING -> R.string.report_status_waiting to MaterialTheme.colorScheme.onSurfaceVariant
                    ReportStatus.OFF -> R.string.report_status_off to MaterialTheme.colorScheme.onSurfaceVariant
                    ReportStatus.REFUSED -> R.string.report_status_refused to HideRed
                    ReportStatus.UNAVAILABLE -> R.string.report_status_unavailable to MaterialTheme.colorScheme.onSurfaceVariant
                }
                // While the report is being made or sent, the bar next to the buttons says it instead.
                if (!working) Text(
                    when (val failure = state.failure) {
                        PrepareResult.TimedOut -> stringResource(R.string.report_prepare_timeout)
                        is PrepareResult.Failed -> stringResource(R.string.report_prepare_failed, failure.reason)
                        else -> stringResource(message)
                    },
                    color = if (state.failure != null) HideRed else color,
                )
                if (!state.offlineOnly) ReachedPicker(selected = reached, onSelect = { reachedCode = it.code })
                SymptomChips(selected = symptoms, onToggle = { symptom -> codes = Symptom.toggled(symptoms, symptom).map { it.code } })
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(ReportDescription.MAX) },
                    label = { Text(stringResource(R.string.report_description_label)) },
                    supportingText = { Text(stringResource(R.string.report_description_why)) },
                    minLines = 2,
                    maxLines = 5,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    colors = app.gameport.core.designsystem.theme.glassTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                app.gameport.core.designsystem.component.LibrariesTick(plan, state.withLibraries, onLibraries)
                if (libraries) app.gameport.core.designsystem.component.DiscordNameField(discord, { discord = it; onDiscordName(it) }, label = app.gameport.core.designsystem.R.string.discord_name_label_required)
                else app.gameport.core.designsystem.component.DiscordNameField(discord, { discord = it; onDiscordName(it) })
                state.savedName?.let { Text(stringResource(R.string.report_saved, it), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                if (state.saveFailed) Text(stringResource(R.string.report_save_failed), color = HideRed, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            // The two ways to take the report, at the bottom of the window and nothing else, so the content keeps its room. They wait until the report is made.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A button that waits says for what, next to it: without this line it only looks broken.
                if (working) ReportStepBar(step, sending = state.sending)
                else if (saving) {
                    Text(stringResource(R.string.report_saving))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                val missing = when {
                    reachedMissing -> R.string.report_reached_missing
                    nameMissing -> R.string.report_discord_missing
                    else -> null
                }
                if (!working && ready && missing != null) Text(stringResource(missing), color = CompatOrange, style = MaterialTheme.typography.bodySmall)
                SharedDialogButtons(
                    listOfNotNull<@Composable (Modifier) -> Unit>(
                        // A report that could not be made is tried again; else it is sent, unless the relay has it with all that was written.
                        if (state.failure != null && !state.ready) {
                            { modifier -> PillButton(stringResource(R.string.report_retry), Icons.Filled.Refresh, onRetry, modifier, ButtonKind.PRIMARY, enabled = !state.busy, height = WindowButtonHeight) }
                        } else if (state.status != ReportStatus.SENT || (written && !state.describedAndSent)) {
                            { modifier ->
                                PillButton(
                                    stringResource(R.string.report_send), Icons.AutoMirrored.Filled.Send, { sentByHand = true; onSend(description, symptoms, reached) },
                                    modifier, ButtonKind.PRIMARY, enabled = ready && !state.busy && !nameMissing && !reachedMissing, height = WindowButtonHeight,
                                )
                            }
                        } else null,
                        { modifier ->
                            PillButton(
                                stringResource(R.string.report_download), Icons.Filled.Download, { onDownload(description, symptoms, reached) },
                                modifier, enabled = ready && !state.busy && !reachedMissing, height = WindowButtonHeight,
                            )
                        },
                    ),
                )
            }
        },
    )
}
