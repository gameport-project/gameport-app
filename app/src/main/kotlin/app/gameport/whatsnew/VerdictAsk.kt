package app.gameport.whatsnew

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.R
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.DialogButtonColumn
import app.gameport.core.designsystem.component.DialogTitle
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Verdict
import kotlinx.coroutines.flow.update

/** The question "did it work?", as a window: it is closed by one of its three buttons, never by a press outside or by Back. */
@Composable
fun VerdictAskHost(viewModel: VerdictAskViewModel = hiltViewModel()) {
    val asked by viewModel.question.collectAsStateWithLifecycle()
    val followUp by viewModel.followUp.collectAsStateWithLifecycle()
    val discordName by viewModel.discordName.collectAsStateWithLifecycle()
    val plan by androidx.compose.runtime.produceState<app.gameport.core.model.LibraryChoice.Pick?>(null, followUp?.appId) { value = followUp?.appId?.let { viewModel.librariesPlan(it) } }
    val steps by viewModel.reportSteps.collectAsStateWithLifecycle()
    followUp?.let { ReportFollowUpDialog(it, steps[it.appId], viewModel::onRetryReport, discordName, viewModel::onDiscordName, plan, viewModel::onLibraries, viewModel::onDownloadReport, viewModel::onSendReport, viewModel::onCloseReport) }
    // The question waits behind the window that follows an answer: only one of the two is on screen.
    val stale by viewModel.stale.collectAsStateWithLifecycle()
    val navigation = LocalVerdictNavigation.current
    stale?.let {
        StaleNoticeDialog(
            it,
            onUpdate = { viewModel.onUpdateApp(); navigation?.openUpdates?.invoke() },
            onPatch = { id -> if (viewModel.onPatchNow(id)) navigation?.openGame?.invoke(id) },
            onProgress = { id -> viewModel.onStaleClosed(); navigation?.openGame?.invoke(id) },
            onClose = viewModel::onStaleClosed,
        )
    }
    if (followUp != null || stale != null) return
    val question = asked ?: return
    if (question.incompatible) {
        IncompatibleAskDialog(question, onWorked = { viewModel.onAnswer(Verdict.WORKS) }, onClose = viewModel::onLater)
        return
    }
    BackdropDialog(
        onDismissRequest = {},
        maxHeight = dialogMaxHeight(),
        title = { DialogTitle(Icons.Filled.Info, stringResource(R.string.verdict_title, question.name), KindBlue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverThumb(question.cover, width = 64.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(if (question.shared) R.string.verdict_shared else R.string.verdict_kept))
                        Text(
                            stringResource(R.string.verdict_where),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            // The answers, then "not now" in white.
            DialogButtonColumn {
                Answer(R.string.verdict_worked, glyph = Glyph.CHECK, tint = OkGreen) { viewModel.onAnswer(Verdict.WORKS) }
                if (viewModel.offersNoControls) Answer(R.string.verdict_no_controls, glyph = Glyph.EXCLAMATION, tint = CompatOrange) { viewModel.onAnswer(Verdict.WORKS, noControls = true) }
                Answer(R.string.verdict_offline_only, glyph = Glyph.NO_NETWORK, tint = CompatOrange) { viewModel.onAnswer(Verdict.OFFLINE_ONLY) }
                Answer(R.string.verdict_failed, glyph = Glyph.CROSS, tint = HideRed) { viewModel.onAnswer(Verdict.FAILS) }
                NotNow(viewModel::onLater)
            }
        },
    )
}

/**
 * Said instead of counting a negative answer when GamePort is behind or the game was patched by an older version: much of what goes wrong is fixed there, and a report about a
 * stale game only costs a look for nothing. Nothing is sent. With a newer GamePort the button starts the update; otherwise the game is already being patched.
 */
@Composable
private fun StaleNoticeDialog(notice: StaleNotice, onUpdate: () -> Unit, onPatch: (Int) -> Unit, onProgress: (Int) -> Unit, onClose: () -> Unit) {
    BackdropDialog(
        onDismissRequest = {},
        maxHeight = dialogMaxHeight(),
        title = {
            DialogTitle(
                Icons.Filled.Warning, stringResource(if (notice.kind == StaleKind.UPDATE_APP) R.string.stale_update_title else R.string.stale_patch_title, notice.name), CompatOrange,
                textColor = CompatOrange, iconSize = 36.dp,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(when (notice.kind) {
                        StaleKind.UPDATE_APP -> R.string.stale_update_body
                        StaleKind.PATCHING -> R.string.stale_patch_body
                        StaleKind.PATCH_LATER -> R.string.stale_later_body
                    }),
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (notice.failed) Text(stringResource(R.string.stale_patch_failed), color = CompatOrange, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.stale_not_counted), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            DialogButtonColumn {
                // The one thing to press is in orange, filled, so it cannot be missed.
                val action: Triple<Int, androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>? = when (notice.kind) {
                    StaleKind.UPDATE_APP -> Triple(R.string.stale_update_action, Icons.Filled.Download, onUpdate)
                    StaleKind.PATCH_LATER -> Triple(R.string.stale_patch_action, Icons.Filled.Build, { onPatch(notice.appId) })
                    StaleKind.PATCHING -> Triple(R.string.stale_progress_action, Icons.Filled.Build, { onProgress(notice.appId) })
                }
                action?.let { (label, icon, click) ->
                    Button(
                        onClick = click,
                        modifier = Modifier.fillMaxWidth().focusRing(Shapes.Pill),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CompatOrange, contentColor = Color.Black),
                    ) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                    }
                }
                NotNow(onClose, R.string.verdict_close, Icons.Filled.Close)
            }
        },
    )
}

/**
 * The question for a game known as incompatible, which was launched all the same: it is not expected to work, so the only thing asked is whether it did. Closing the window
 * sends nothing, and the question is not asked again for this version of GamePort.
 */
@Composable
private fun IncompatibleAskDialog(question: VerdictQuestion, onWorked: () -> Unit, onClose: () -> Unit) {
    BackdropDialog(
        onDismissRequest = {},
        maxHeight = dialogMaxHeight(),
        title = { DialogTitle(Icons.Filled.Info, stringResource(R.string.verdict_incompatible_title, question.name), KindBlue) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverThumb(question.cover, width = 64.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.verdict_incompatible_body))
                    Text(
                        stringResource(if (question.shared) R.string.verdict_incompatible_sent else R.string.verdict_kept),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            DialogButtonColumn {
                Answer(R.string.verdict_worked, glyph = Glyph.CHECK, tint = OkGreen, onClick = onWorked)
                NotNow(onClose, R.string.verdict_close, Icons.Filled.Close)
            }
        },
    )
}

@Composable
private fun Answer(text: Int, glyph: Glyph, tint: Color, onClick: () -> Unit) {
    GlassButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        // The marks are the ones of the labels of the games; only they are in colour, the buttons are the same as everywhere else.
        CompatGlyph(glyph, tint, height = 14.dp)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(text))
    }
}

/** The way out, in white: a plain filled button, so it stands apart from the three answers. */
@Composable
private fun NotNow(onClick: () -> Unit, label: Int = R.string.verdict_later, icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Filled.Schedule) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().focusRing(Shapes.Pill),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label))
    }
}
