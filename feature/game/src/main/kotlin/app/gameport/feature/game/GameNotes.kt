package app.gameport.feature.game

import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.component.WindowHeader
import app.gameport.core.designsystem.shell.ShellWindow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.layout.detailCoverWidth
import app.gameport.core.designsystem.layout.WindowSize
import androidx.compose.ui.unit.Dp
import app.gameport.core.designsystem.component.GlassIconButton
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Shapes

/** The narrowest and widest the card of the notifications is in a wide window, the share of the window it takes between them, and the least height it is given. */
private val NOTES_MIN_WIDTH = 300.dp
private val NOTES_MAX_WIDTH = 400.dp
private const val NOTES_WIDTH_SHARE = 0.42f
private val NOTES_MIN_HEIGHT = 160.dp

/** The least the heading keeps beside the card; narrower, the card goes over it rather than squeezing it. */
private val HEADING_MIN_WIDTH = 200.dp

private val WindowSize.notesWidth: Dp get() = if (compact) NOTES_MAX_WIDTH else (width * NOTES_WIDTH_SHARE).coerceIn(NOTES_MIN_WIDTH, NOTES_MAX_WIDTH)

/** The room the heading of the page leaves to the card at its right, so the title, the labels and the action stay in view. */
internal val WindowSize.notesRoom: Dp
    get() = if (!compact && width - Dimens.PageSide * 2 - detailCoverWidth - 20.dp - notesWidth >= HEADING_MIN_WIDTH) notesWidth + Dimens.BlockGap else 0.dp

/**
 * Every notification of the game, in one list: the new version, the newer patch, what the issues of the game say, then the saves and the adaptation. Only an installed game has them.
 * While an update or a patch goes on, its progress is in the page's own card instead.
 */
@Composable
internal fun gameNotes(content: GameUiState.Content, flags: GameFlags, actions: GameActions, dialogs: GameDialogsState): List<NoteItem> {
    if (!flags.installed || flags.gone) return emptyList()
    val repatchAction = stringResource(R.string.issue_patch_outdated_action)
    return listOfNotNull(
        if (flags.updatePending) NoteItem(stringResource(R.string.issue_update_available), NoteColors.Green, NoteColors.GreenText, actions.onUpdate, stringResource(R.string.issue_update_action), actionIcon = Icons.Filled.Download) else null,
        if (content.family?.needsRepatch == true && content.repatch == Repatch.None) NoteItem(stringResource(R.string.game_family_repatch), NoteColors.Orange, NoteColors.OrangeText, actions.onRepatch, repatchAction, actionIcon = Icons.Filled.Build) else null,
        if (flags.patchPending) NoteItem(stringResource(R.string.issue_patch_outdated), NoteColors.Orange, NoteColors.OrangeText, actions.onRepatch, repatchAction, actionIcon = Icons.Filled.Build) else null,
    ) + issueNotes(
        issues = content.issues,
        busy = flags.busy,
        onPermissions = actions.onOpenPermissions,
        onConflict = actions.onResolveConflict,
        onSaves = actions.onOpenSaves,
        onControllers = actions.onOpenControllers,
        onActivateFrame = actions.onActivateFrame,
        onAskRepair = { dialogs.repair = true },
        onAskReinstall = { dialogs.reinstall = true },
        onReinstallWorks = actions.onReinstallWorks,
        onControllersRead = actions.onControllersRead,
    ) + listOfNotNull(
        if (content.savesNotSynced) NoteItem(stringResource(R.string.game_attention_saves), NoteColors.Orange, NoteColors.OrangeText, actions.onOpenSaves) else null,
        // Opening the options is looking at what was said: the line goes, and with it its part of the number on the bell.
        if (content.compatNotice) NoteItem(stringResource(R.string.game_attention_compat), NoteColors.Orange, NoteColors.OrangeText, { actions.onCompatNoticeSeen(); actions.onOpenCompat() }, onRead = actions.onCompatNoticeSeen) else null,
    )
}

/**
 * The window of the notifications, under the bell, over the page, which stays usable: it opens when the page does. [bellFromEnd] places the arrow under the bell.
 */
@Composable
internal fun NotesWindow(notes: List<NoteItem>, bellFromEnd: Dp?, onClose: () -> Unit) {
    ShellWindow(open = true, onDismiss = onClose, arrowFromEnd = bellFromEnd, modal = false) {
        WindowHeader(stringResource(R.string.game_notifications_title), stringResource(R.string.game_actions_close), onClose)
        NoteLines(notes)
    }
}

/** One line for each notification, as wide as the window, its words from the left; tapping a line opens the page it is about. */
@Composable
private fun NoteLines(notes: List<NoteItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val readLabel = stringResource(R.string.issue_mark_read)
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 48.dp) { notes.forEach { note ->
            Column(
                Modifier.fillMaxWidth().clip(Shapes.Cover).let { base -> note.onClick?.let { base.clickable(onClick = it) } ?: base }.padding(horizontal = 4.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(note.dot))
                    Text(note.text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = note.textColor)
                    // A note that leads somewhere has a chevron, one that does something has its button; one with two buttons has them under its words.
                    if (note.secondAction == null) {
                        if (note.action != null) NoteButton(note.action, note.actionIcon, note.actionEnabled, note.onClick ?: {})
                        else if (note.onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    // A notice that only informs can be marked as read: the line goes and does not come back.
                    note.onRead?.let { GlassIconButton(onClick = it, modifier = Modifier.minimumInteractiveComponentSize().size(28.dp)) { Icon(Icons.Filled.Check, contentDescription = readLabel, modifier = Modifier.size(16.dp)) } }
                }
                if (note.secondAction != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        NoteButton(note.secondAction, note.secondIcon, true, note.onSecond)
                        note.action?.let { NoteButton(it, note.actionIcon, note.actionEnabled, note.onClick ?: {}) }
                    }
                }
            }
        } }
    }
}

@Composable
private fun NoteButton(label: String, icon: ImageVector?, enabled: Boolean, onClick: () -> Unit) {
    PillButton(label, icon, onClick, enabled = enabled, height = Dimens.ControlSmall)
}
