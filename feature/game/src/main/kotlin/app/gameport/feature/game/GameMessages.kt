package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.InkMuted
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.GameIssue
import app.gameport.core.model.GameNotice
import app.gameport.core.model.pick

/** The messages of the page. [blocking]: something stops the player. */
internal class PageMessages(val lines: List<NoticeLine>, val blocking: Boolean, val hasIssues: Boolean)

/**
 * The buttons of a message. They go to the far end of its line, or, with [ownLine] and on a phone, under its words, wrapping when they do not fit on one line.
 */
@OptIn(ExperimentalLayoutApi::class)
internal fun lineActions(ownLine: Boolean = false, buttons: @Composable () -> Unit): @Composable () -> Unit = {
    val full = ownLine || windowSize().compact
    FlowRow(
        if (full) Modifier.fillMaxWidth() else Modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { buttons() }
}

/** What the page says about the game, one line each, in this order. A game with no licence any more says only that, with the uninstall. */
@Composable
internal fun gameMessages(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, dialogs: GameDialogsState): PageMessages {
    val lines = mutableListOf<NoticeLine>()
    if (flags.gone) {
        lines += NoticeLine(
            text = stringResource(R.string.game_gone),
            actions = lineActions { PillButton(stringResource(R.string.game_gone_uninstall), Icons.Filled.Delete, actions.onUninstall, kind = ButtonKind.DESTRUCTIVE) },
        )
    } else {
        lines += compatLines(content)
        lines += noticeLines(content, side)
        lines += requestLines(side, actions)
    }
    // The game was patched by another GamePort of this device: it starts and updates it, this one leaves it alone.
    if (!flags.gone) flags.otherGamePort?.let { lines += NoticeLine(stringResource(R.string.game_other_gameport, it)) }
    flags.expansionMissing?.takeIf { !flags.gone }?.let { missing ->
        // The repair is what the game needs, so it comes first and filled; playing as it is stays possible, as the second choice.
        lines += NoticeLine(
            title = stringResource(R.string.game_expansion_title),
            text = pluralStringResource(R.plurals.issue_expansion_missing, missing.missing, missing.missing),
            actions = lineActions(ownLine = true) {
                PillButton(stringResource(R.string.issue_expansion_unchecked_action), Icons.Filled.Download, { dialogs.repair = true }, kind = ButtonKind.PRIMARY, enabled = !flags.busy)
                PillButton(stringResource(R.string.game_expansion_play_anyway), Icons.Filled.PlayArrow, { dialogs.play(flags, actions) }, enabled = !flags.busy)
            },
        )
    }
    // Before a copy of the game goes with saves that may be only there: why it was stopped, and the choice. It takes the place of the message of a refused game, which led to it.
    val asksAboutSaves = side.savesAsk.question != null && flags.installed && !flags.busy
    if (asksAboutSaves && !flags.gone) savesQuestionLine(side.savesAsk)?.let { lines += it }
    val refused = flags.refused && !flags.gone && !(asksAboutSaves && side.savesAsk.question?.oldCopy == false)
    if (refused) {
        // Playing as it is is not offered: the device stops the game before it runs. Installing it again under a name of GamePort's own is the way past a device that refuses the
        // name the game carries.
        lines += NoticeLine(
            title = stringResource(R.string.game_refused_title),
            text = stringResource(if (side.storeDisguise) R.string.game_refused_body else R.string.game_refused_body_rename),
            actions = lineActions { PillButton(stringResource(R.string.issue_refused_action), Icons.Filled.Build, actions.onReinstallRenamed, kind = ButtonKind.PRIMARY, enabled = !flags.busy) },
        )
    }
    // After a run with the player's own controller mapping: whether the controls worked, gone once answered.
    if (!flags.gone && side.controllerFeedback.visible && content.vrDevice && flags.installed && content.repatch == Repatch.None) lines += controllerFeedbackLine(side.controllerFeedback)
    val issues = if (!flags.gone && flags.installed) issueLines(content, side, actions, dialogs) else emptyList()
    // A last run that stopped answering, unless the lines of the issues already tell of a problem with it: a crash is told there, once, and can be closed.
    val suspected = content.issues.any { it is GameIssue.ProblemSuspected }
    val silent = side.report.lastRun?.takeIf { !flags.gone && flags.installed && !suspected && it.stoppedAnswering }
    silent?.let { run ->
        lines += NoticeLine(
            title = stringResource(R.string.game_run_end_silent, run.stats.handedOverSeconds),
            titleColor = DangerRed,
            text = stringResource(R.string.game_crash_text),
            dot = DangerRed,
            actions = lineActions { PillButton(stringResource(R.string.report_short), Icons.Filled.BugReport, { dialogs.report = true }) },
        )
    }
    lines += issues
    val crashed = !flags.gone && flags.installed && content.issues.any { it is GameIssue.ProblemSuspected && it.crash }
    return PageMessages(lines, blocking = !flags.gone && (content.incompatible != null || refused || silent != null || crashed), hasIssues = issues.isNotEmpty())
}

/** Why the game cannot run, or that it was tried offline, then what is to be known though it runs. */
@Composable
private fun compatLines(content: GameUiState.Content): List<NoticeLine> {
    val language = LocalConfiguration.current.locales[0].language
    val incompatible = content.incompatible
    return listOfNotNull(
        when {
            incompatible != null -> NoticeLine(incompatible.text.pick(language).replaceFirstChar { it.uppercase() }, incompatible.title.pick(language), DangerRed)
            content.compat?.offlineTested == true -> NoticeLine(stringResource(R.string.game_compat_offline), dot = InkMuted)
            // (A result with few answers is not told here: it is not taken into account.)
            else -> null
        },
        content.warning?.let { NoticeLine(it.text.pick(language).replaceFirstChar { c -> c.uppercase() }, it.title.pick(language), CompatOrange) },
    )
}

/** The messages of the game, apart from its compatibility: orange for a warning, blue for an information. */
@Composable
private fun noticeLines(content: GameUiState.Content, side: GameSide): List<NoticeLine> {
    val language = LocalConfiguration.current.locales[0].language
    // A game Steam lists as VR whose Android version holds none says so first (see FlatByContent).
    val flat = if (content.flatByFiles) GameNotice(
        appId = 0, id = "flat-by-files",
        title = mapOf(language to stringResource(R.string.game_flat_title)),
        text = mapOf(language to stringResource(R.string.game_flat_text)),
    ) else null
    return (listOfNotNull(flat) + side.notices).map { notice ->
        NoticeLine(notice.text.pick(language).replaceFirstChar { it.uppercase() }, notice.title.pick(language), if (notice.isInfo) KindBlue else CompatOrange)
    }
}

/** What the developer asks of this player about the game, as plain text, with "Understood" (hides it here) and "Cannot test" (hides it and tells the relay). */
@Composable
private fun requestLines(side: GameSide, actions: GameActions): List<NoticeLine> = side.playerRequests.map { request ->
    NoticeLine(
        title = stringResource(R.string.request_title),
        text = request.text,
        dot = KindBlue,
        actions = lineActions(ownLine = true) {
            PillButton(stringResource(R.string.request_understood), Icons.Filled.Check, { actions.onRequestUnderstood(request.id) })
            PillButton(stringResource(R.string.request_cannot), Icons.Filled.Close, { actions.onRequestCannotTest(request.id) })
        },
    )
}

/** The messages in their block. The steps of the tour point at it for the problems, and for Play when it holds it ([anchorActions]). */
@Composable
internal fun GameMessages(messages: PageMessages, anchorActions: Boolean) {
    if (messages.lines.isEmpty()) return
    Box(if (anchorActions) Modifier.tourTarget(TourIds.GAME_ACTIONS) else Modifier) {
        NoticeBlock(messages.lines, if (messages.hasIssues) Modifier.tourTarget(TourIds.GAME_ISSUES) else Modifier, blocking = messages.blocking)
    }
}
