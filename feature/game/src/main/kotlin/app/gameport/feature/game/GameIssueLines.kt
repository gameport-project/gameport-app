package app.gameport.feature.game

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.installErrorText
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.DangerRed
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.GameIssue

/** What needs the player's attention on an installed game, each with the way to deal with it. */
@Composable
internal fun issueLines(content: GameUiState.Content, side: GameSide, actions: GameActions, dialogs: GameDialogsState): List<NoticeLine> {
    val report = side.report
    val lines = mutableListOf<NoticeLine>()
    // (The progress of a patch is in the card of the install, above.)
    (content.repatch as? Repatch.Failed)?.let { failed ->
        lines += issue(
            message = stringResource(R.string.issue_patch_failed, installErrorText(failed.error)),
            actions = listOf(Action(stringResource(R.string.game_retry), Icons.Filled.Refresh, onClick = if (GameIssue.UpdateAvailable in content.issues) actions.onUpdate else actions.onRepatch)),
            onClose = actions.onDiscard,
        )
    }
    // The frame rate chosen was not accepted by the device: it was put back to the game's own, and the rates the device accepts are said.
    report.rateReset?.let {
        lines += issue(
            message = stringResource(R.string.issue_rate_reset, it.asked, it.accepted.joinToString(", ") { rate -> "$rate Hz" }),
            info = true,
            actions = listOf(Action(stringResource(R.string.issue_rate_change), Icons.Filled.Speed) { report.onDismissRateReset(); actions.onOpenPerformance() }),
            onClose = report.onDismissRateReset,
        )
    }
    // The last run could not keep up with an image much larger than usual for this device (the one it really drew): a lower resolution often helps.
    val change = Action(stringResource(R.string.issue_rate_change), Icons.Filled.Speed) { report.onCloseResolutionAdvice(); actions.onOpenPerformance() }
    report.lastRun?.takeIf { it.adviseLowerResolution }?.let {
        val image = it.stats.shownImage
        val percent = it.resolutionPercent
        lines += issue(
            message = if (percent != null) stringResource(R.string.issue_resolution_slow, image?.first ?: 0, image?.second ?: 0, percent)
            else stringResource(R.string.issue_resolution_slow_no_screen, image?.first ?: 0, image?.second ?: 0),
            actions = listOf(change),
            onClose = report.onCloseResolutionAdvice,
        )
    }
    // The last run stayed under its frame rate most of the time: a rate the game already reaches, or a smaller image, gives a steadier picture.
    report.lastRun?.steadier?.let {
        lines += issue(
            message = if (it.rate != null) stringResource(R.string.issue_steadier_rate, it.median, it.target, it.rate!!) else stringResource(R.string.issue_steadier_resolution, it.median, it.target),
            info = true,
            actions = listOf(change),
            onClose = report.onCloseResolutionAdvice,
        )
    }
    // A problem the game seems to have had: the report that can be sent is offered here (the rest of what is said about the game is in the notifications).
    content.issues.filterIsInstance<GameIssue.ProblemSuspected>().firstOrNull()?.let { problem ->
        // A run that also stopped answering says after how long.
        val silent = report.lastRun?.takeIf { !problem.crash && it.stoppedAnswering }
        lines += issue(
            title = when {
                problem.crash -> stringResource(R.string.game_crash_title)
                silent != null -> stringResource(R.string.game_run_end_silent, silent.stats.handedOverSeconds)
                else -> null
            },
            serious = problem.crash,
            message = stringResource(if (problem.crash || silent != null) R.string.game_crash_text else R.string.issue_problem_short),
            actions = listOf(
                // The game closed within seconds or crashed: the same checks as the menu's entry, in the same window.
                Action(stringResource(R.string.troubleshoot_button), Icons.Filled.Healing, ButtonKind.ATTENTION, side.troubleshoot.onStart),
                Action(stringResource(R.string.report_short), Icons.Filled.BugReport) { dialogs.report = true },
            ),
            onClose = report.onDismissProblem,
        )
        // The game crashed while the player had choices on the Performance page: they may be the cause, and one button turns them off. A game that merely closed early is not blamed on them.
        content.performanceChoices?.takeIf { problem.crash }?.let { choices ->
            val levels = stringResource(R.string.issue_performance_levels)
            val on = buildList {
                if (choices.refreshRate != 0) add("${choices.refreshRate} Hz")
                if (choices.resolutionPercent != 0) add("${choices.resolutionPercent} %")
                if (choices.cpuLevel != -1 || choices.gpuLevel != -1) add(levels)
            }.joinToString(", ")
            lines += issue(
                message = stringResource(R.string.issue_performance_crash, on),
                actions = listOf(Action(stringResource(R.string.issue_performance_action), Icons.Filled.Speed, onClick = actions.onTurnOffPerformance)),
                // The same cross as the message above, which it belongs to: closing one closes both, since the advice only exists for that problem.
                onClose = report.onDismissProblem,
            )
        }
    }
    return lines
}

private class Action(val label: String, val icon: ImageVector, val kind: ButtonKind = ButtonKind.SECONDARY, val onClick: () -> Unit)

/** A line with its buttons, then the round cross that closes it. [info]: a notice rather than a problem. [serious]: told in red, title included. */
@Composable
private fun issue(message: String, actions: List<Action>, onClose: () -> Unit, info: Boolean = false, title: String? = null, serious: Boolean = false): NoticeLine {
    val closeLabel = stringResource(R.string.issue_dismiss)
    return NoticeLine(
        text = message,
        title = title,
        titleColor = if (serious) DangerRed else Color.White,
        dot = if (serious) DangerRed else if (info) KindBlue else CompatOrange,
        actions = lineActions(ownLine = actions.size > 1) {
            actions.forEach { PillButton(it.label, it.icon, it.onClick, kind = it.kind) }
            CircleButton(Icons.Filled.Close, closeLabel, onClose)
        },
    )
}
