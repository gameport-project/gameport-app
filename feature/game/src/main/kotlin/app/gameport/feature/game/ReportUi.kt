package app.gameport.feature.game

import app.gameport.core.sync.ReportStep
import app.gameport.core.designsystem.component.SharedDialogButtons
import app.gameport.core.designsystem.component.WindowButtonHeight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.automirrored.filled.Send
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import app.gameport.core.designsystem.component.BackdropDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.model.Symptom
import app.gameport.core.sync.ReportStatus
import app.gameport.core.sync.Suspicion

/** The longest description the field takes: what the report keeps (see ProblemReporter.MAX_DESCRIPTION). */
private const val MAX_DESCRIPTION_SHOWN = 2000

/** Where the problem report stands. */
internal sealed interface ReportProgress {
    data object Idle : ReportProgress

    data object Working : ReportProgress

    /** The report was made and handed to the sender; [status] is where it stands. */
    data class Done(val status: ReportStatus) : ReportProgress
}

/** What the game page needs to offer a problem report. */
internal class ReportActions(
    val suspicion: Suspicion?,
    val progress: ReportProgress,
    /** The description, what was ticked, the Discord name (empty for none), and whether the game's libraries go with the report, whether the game works, and the paths of the game's files that go beside it. */
    val onSend: (String, Set<Symptom>, String, Boolean, Boolean, Set<String>) -> Unit,
    val onDismissProblem: () -> Unit,
    val onResetProgress: () -> Unit,
    /** The Discord name given with an earlier report: it fills the field, so it is never asked again and can still be changed. */
    val discordName: String = "",
    /** A frame rate the device does not accept was taken off the game: the page says so, with the rates it accepts, until the note is closed. */
    val rateReset: app.gameport.core.model.RateReset? = null,
    val onDismissRateReset: () -> Unit = {},
    /** What is being done for this game's report, while something is. */
    val step: app.gameport.core.sync.ReportStep? = null,
    /** What the game's last run measured (null when it measured nothing), and the way to close the advice on the resolution it may lead to. */
    val lastRun: LastRun? = null,
    val onCloseResolutionAdvice: () -> Unit = {},
    /** The libraries that would go with the report (null while not known, or when the game is not installed). */
    val librariesPlan: suspend () -> app.gameport.core.model.LibraryChoice.Pick? = { null },
    /** The files of the game the player can choose to send (null while not known, or when the game is not installed), and where the ones already chosen stand. */
    val filesOffer: suspend () -> app.gameport.core.sync.GameFilesOffer? = { null },
    val filesState: app.gameport.core.sync.GameFilesState = app.gameport.core.sync.GameFilesState.Idle,
    val onSendFiles: (Set<String>) -> Unit = {},
    val onFilesSeen: () -> Unit = {},
) {
    companion object {
        val None = ReportActions(null, ReportProgress.Idle, { _, _, _, _, _, _ -> }, {}, {})
    }
}

@Composable
internal fun ReportDialog(gameName: String, report: ReportActions, onClose: () -> Unit) {
    var description by rememberSaveable { mutableStateOf("") }
    var codes by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val symptoms = Symptom.parse(codes)
    // The name is filled in from the last report, so it is never asked again; what is typed here replaces it when the report is sent.
    var discord by rememberSaveable(report.discordName) { mutableStateOf(report.discordName) }
    // The game's libraries can go in the same report; the project then needs a Discord name to talk about them.
    val plan by produceState<app.gameport.core.model.LibraryChoice.Pick?>(null) { value = report.librariesPlan() }
    var withLibraries by rememberSaveable { mutableStateOf(false) }
    // Files of the game can follow the report: the list is open at once, with its boxes ticked, when the project asked for some. Not again while a first sending is under way.
    // Read again once files have gone, so the ones the project has are no longer ticked when the report itself has to be sent again from this window.
    val filesSent = (report.filesState as? app.gameport.core.sync.GameFilesState.Done)?.result == app.gameport.core.sync.GameFilesResult.SENT
    val offer by produceState<app.gameport.core.sync.GameFilesOffer?>(null, filesSent) { value = report.filesOffer() }
    var filesOpened by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var filesChosen by rememberSaveable { mutableStateOf<List<String>?>(null) }
    androidx.compose.runtime.LaunchedEffect(filesSent) { if (filesSent) filesChosen = null }
    val filesBusy = report.filesState is app.gameport.core.sync.GameFilesState.Sending
    val filesOpen = !filesBusy && offer != null && (filesOpened ?: (offer?.wanted?.isNotEmpty() == true))
    val chosen = filesChosen?.toSet() ?: offer?.wanted.orEmpty()
    val files = if (filesOpen) offer?.files.orEmpty().filter { it.path in chosen } else emptyList()
    val filesTooLarge = app.gameport.core.model.GameFileChoice.tooLarge(files)
    // A report is not always a failure: a game that works can still send one (its controls, a detail). Said here, the answer stays "it works" instead of becoming "it did not work".
    var works by rememberSaveable { mutableStateOf(false) }
    val libraries = withLibraries && !filesOpen && plan?.included?.isNotEmpty() == true
    val nameNeeded = libraries || files.isNotEmpty()
    val nameMissing = nameNeeded && app.gameport.core.model.DiscordName.clean(discord).isEmpty()
    // Once the report has reached the project the window stays, so the Discord button can be reached: the close button ends it.
    val progress = report.progress
    val sent = progress is ReportProgress.Done && progress.status == ReportStatus.SENT
    BackdropDialog(
        onDismissRequest = onClose,
        title = { app.gameport.core.designsystem.component.TiledDialogTitle(Icons.Filled.BugReport, stringResource(R.string.report_title)) },
        minWidth = app.gameport.core.designsystem.component.WindowWidth,
        maxWidth = app.gameport.core.designsystem.component.WindowWidth,
        padding = app.gameport.core.designsystem.component.WindowPadding,
        text = {
            if (sent) Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                app.gameport.core.designsystem.component.ReportSentMark()
                Text(stringResource(R.string.report_sent_discord))
                GameFilesOutcome(report.filesState, report.onSendFiles)
                app.gameport.core.designsystem.component.DiscordButton()
            } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.report_message, gameName))
                // The long list of what the report holds is there on request, so the window is not a wall of text.
                var showContents by rememberSaveable { mutableStateOf(false) }
                app.gameport.core.designsystem.component.GlassChip(
                    label = stringResource(if (showContents) R.string.report_contents_hide else R.string.report_contents_show),
                    onClick = { showContents = !showContents },
                    leading = { Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    verticalPadding = 8.dp,
                )
                if (showContents) Text(stringResource(R.string.report_contents), color = MaterialTheme.colorScheme.onSurfaceVariant)
                app.gameport.core.designsystem.component.GlassChip(
                    label = stringResource(if (works) R.string.report_works_on else R.string.report_works_off),
                    onClick = { works = !works },
                    leading = { Icon(if (works) Icons.Filled.CheckCircle else Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    verticalPadding = 8.dp,
                )
                app.gameport.core.designsystem.component.SymptomChips(selected = symptoms, onToggle = { symptom -> codes = Symptom.toggled(symptoms, symptom).map { it.code } })
                // Optional, and said to matter: the files show how the game ran, only the player knows what was seen.
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(MAX_DESCRIPTION_SHOWN) },
                    label = { Text(stringResource(R.string.report_description_label)) },
                    supportingText = { Text(stringResource(R.string.report_description_why)) },
                    minLines = 2,
                    maxLines = 5,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    colors = app.gameport.core.designsystem.theme.glassTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                // Optional, and kept for the next time: the way for the project to talk to the player about their answers.
                if (!filesOpen) app.gameport.core.designsystem.component.LibrariesTick(plan, withLibraries, onCheckedChange = { withLibraries = it })
                offer?.takeIf { !filesBusy }?.let { GameFilesStep(it, filesOpen, chosen, onOpen = { open -> filesOpened = open }, onChosen = { paths -> filesChosen = paths.toList() }) }
                if (nameNeeded) app.gameport.core.designsystem.component.DiscordNameField(discord, { discord = it }, label = app.gameport.core.designsystem.R.string.discord_name_label_required)
                else app.gameport.core.designsystem.component.DiscordNameField(discord, { discord = it })
            }
        },
        maxHeight = app.gameport.core.designsystem.layout.dialogMaxHeight(),
        // The outcome and the two buttons stay in view whatever the height of the window: the form scrolls above them, so the button to send is never out of sight.
        pinned = {
            if (sent) {
                PillButton(stringResource(R.string.report_close), Icons.Filled.Close, onClose, Modifier.fillMaxWidth(), height = WindowButtonHeight)
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GameFilesOutcome(report.filesState, report.onSendFiles)
                when (val progress = report.progress) {
                    ReportProgress.Idle -> Unit
                    ReportProgress.Working -> ReportStepBar(report.step, sending = true)
                    is ReportProgress.Done -> {
                        ReportOutcome(progress.status)
                        // A report that did not go is the case where the Discord is the way left to be heard.
                        app.gameport.core.designsystem.component.DiscordButton()
                    }
                }
                // Said next to the button, whatever part of the form is in view: files never leave without being told, and a button that waits says for what.
                GameFilesRecap(files, filesTooLarge)
                if (nameMissing) Text(stringResource(R.string.report_name_missing), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                SharedDialogButtons(
                    listOf<@Composable (Modifier) -> Unit>(
                        { PillButton(stringResource(R.string.report_close), Icons.Filled.Close, onClose, it, height = WindowButtonHeight) },
                        {
                            PillButton(
                                stringResource(R.string.report_send), Icons.AutoMirrored.Filled.Send, { report.onSend(description, symptoms, discord, libraries, works, files.map { file -> file.path }.toSet()) },
                                it, ButtonKind.PRIMARY, enabled = report.progress != ReportProgress.Working && !nameMissing && !filesTooLarge, height = WindowButtonHeight,
                            )
                        },
                    ),
                )
            }
        },
    )
}

/** Where the work on a report stands, with a bar: how much went when it is being sent. With no step yet, [sending] tells which of the two is about to happen. */
@Composable
fun ReportStepBar(step: ReportStep?, sending: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when (step) {
                ReportStep.Waiting -> stringResource(R.string.report_waiting)
                ReportStep.Preparing -> stringResource(R.string.report_working)
                is ReportStep.Sending -> stringResource(R.string.report_sending_part, (step.fraction * 100).toInt())
                null -> stringResource(if (sending) R.string.report_sending else R.string.report_working)
            },
        )
        val fraction = (step as? ReportStep.Sending)?.fraction
        if (fraction != null && fraction < 1f) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** What became of the report the player sent. */
@Composable
private fun ReportOutcome(status: ReportStatus) {
    val (text, error) = when (status) {
        ReportStatus.SENT -> R.string.report_status_sent to false
        ReportStatus.WAITING -> R.string.report_status_waiting to false
        ReportStatus.REFUSED, ReportStatus.OFF -> R.string.report_status_refused to true
        ReportStatus.UNAVAILABLE -> R.string.report_status_unavailable to true
    }
    if (error) Text(stringResource(text), color = MaterialTheme.colorScheme.error) else GlassChip(stringResource(text))
}
