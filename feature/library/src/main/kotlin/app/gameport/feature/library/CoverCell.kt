package app.gameport.feature.library

import app.gameport.core.designsystem.component.ConfirmDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.icu.util.ULocale
import android.text.format.Formatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.card.CardAction
import app.gameport.core.designsystem.component.card.CardButtonKind
import app.gameport.core.designsystem.component.card.CardColors
import app.gameport.core.designsystem.component.card.CardLine
import app.gameport.core.designsystem.component.card.LineIcon
import app.gameport.core.designsystem.component.card.verdictLine
import app.gameport.core.designsystem.component.durationText
import app.gameport.core.designsystem.component.timeAgo
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.Game
import app.gameport.core.designsystem.R as DesignR

/** What a cover of the library can ask for. */
internal data class CoverActions(
    val onOpen: (Int) -> Unit,
    val onMenu: (Game) -> Unit,
    val onPlay: (Game) -> Unit,
    val onHighlight: (Int) -> Unit,
    val onInstall: (Game) -> Unit,
    val onCancel: (Int) -> Unit,
    val onUpdate: (Game) -> Unit,
    val onRepatch: (Int) -> Unit,
    /** True when installing from a card would skip a choice or a warning the game's page gives. */
    val installNeedsPage: (Game) -> Boolean,
)

/** The actions of the covers of a page, from its view model and its way of opening, starting and pointing at a game. */
@Composable
internal fun coverActions(viewModel: LibraryViewModel, onOpen: (Int) -> Unit, onPlay: (Game) -> Unit, onMenu: (Game) -> Unit, onHighlight: (Int) -> Unit): CoverActions =
    remember(viewModel, onOpen, onPlay, onMenu, onHighlight) {
        CoverActions(onOpen, onMenu, onPlay, onHighlight, viewModel::onInstall, viewModel::onCancel, viewModel::onUpdate, viewModel::onRepatch, viewModel::installNeedsPage)
    }

/** A cover of [game] with its entry of the state. */
@Composable
internal fun CoverCell(game: Game, cell: CellState, actions: CoverActions, modifier: Modifier = Modifier) {
    val appId = game.appId
    val running = cell.running?.takeIf { it.stage != RunningStage.FAILED }
    val work = running?.takeIf { it.stage != RunningStage.CHOICE }?.let { CardWork(it.percent?.let { percent -> percent / 100f }) }
    // A download given up is deleted: the player is asked first. A patch of the installed game, or an install under way, loses nothing.
    val deletes = running != null && !running.repatch && (running.stage == RunningStage.QUEUED || running.stage == RunningStage.DOWNLOADING)
    var asking by remember(appId, deletes) { mutableStateOf(false) }
    LibraryCoverCard(
        game = game,
        onClick = { actions.onOpen(appId) },
        onLongClick = { actions.onMenu(game) },
        compat = cell.compat,
        work = work,
        showName = cell.showName,
        hoverFace = cell.hoverFace,
        actions = coverButtons(game, cell, actions, running, onCancel = { if (deletes) asking = true else actions.onCancel(appId) }),
        onHighlightChanged = { active -> if (active) actions.onHighlight(appId) },
        modifier = modifier,
    ) { coverLines(game, cell, running) }
    if (asking) {
        ConfirmDialog(
            title = stringResource(R.string.library_cancel_title),
            text = stringResource(if (cell.installed) R.string.library_cancel_update_text else R.string.library_cancel_install_text, game.name),
            confirmLabel = stringResource(DesignR.string.card_cancel),
            confirmIcon = Icons.Filled.Close,
            dismissLabel = stringResource(R.string.library_cancel_keep),
            dismissIcon = Icons.Filled.Download,
            onConfirm = {
                asking = false
                actions.onCancel(appId)
            },
            onDismiss = { asking = false },
            danger = true,
        )
    }
}

/** Cancel while something runs, or the way to the choice it waits for. Else Play (with the update, or else the patch, beside it) or Install. */
@Composable
private fun coverButtons(game: Game, cell: CellState, actions: CoverActions, running: CardRunning?, onCancel: () -> Unit): List<CardAction> {
    val appId = game.appId
    if (running != null) {
        if (running.stage == RunningStage.CHOICE) {
            return listOf(CardAction(stringResource(DesignR.string.card_choose), Icons.Filled.QuestionMark) { actions.onOpen(appId) })
        }
        // As on the game's page, nothing can be given up while it is being patched or finished. A patch being installed may have removed the old copy
        // already (a move to another package name): it is left alone unless Android's window was closed.
        val fixed = running.stage == RunningStage.PATCHING || running.stage == RunningStage.FINISHING ||
            (running.repatch && running.stage == RunningStage.INSTALLING && !running.waitingForConfirmation)
        if (fixed) return emptyList()
        return listOf(CardAction(stringResource(DesignR.string.card_cancel), Icons.Filled.Close, onClick = onCancel))
    }
    if (!cell.installed) {
        val install = stringResource(DesignR.string.card_install)
        return listOf(CardAction(install, Icons.Filled.Download) {
            val pageFirst = cell.running?.stage == RunningStage.FAILED || cell.compat == CompatLevel.FAILS || cell.incompatible || actions.installNeedsPage(game)
            if (pageFirst) actions.onOpen(appId) else actions.onInstall(game)
        })
    }
    val play = CardAction(stringResource(R.string.library_play), Icons.Filled.PlayArrow) { actions.onPlay(game) }
    // An update patches the game again: it comes before the patch alone.
    val second = when {
        cell.updatable -> CardAction(stringResource(DesignR.string.card_update), Icons.Rounded.Download, CardButtonKind.UPDATE) { actions.onUpdate(game) }
        cell.patchToApply -> CardAction(stringResource(DesignR.string.card_patch), Icons.Filled.Build, CardButtonKind.PATCH) { actions.onRepatch(appId) }
        else -> null
    }
    return listOfNotNull(play, second)
}

/** What waits for the player, what players say, the achievements, then when it was last played and for how long. Nothing is asked of Steam. */
@Composable
private fun coverLines(game: Game, cell: CellState, running: CardRunning?, details: ResumeViewModel = hiltViewModel()): List<CardLine> {
    val appId = game.appId
    val installed = cell.installed
    val info by remember(appId) { details.observe(appId) }.collectAsStateWithLifecycle(ResumeInfo())
    val lines = mutableListOf<CardLine>()
    fun note(text: String, icon: LineIcon, tint: androidx.compose.ui.graphics.Color) = lines.add(CardLine(text, icon, tint))
    // With an update to take, which patches the game again, the patch is not spoken of.
    if (cell.patchToApply && !cell.updatable && !cell.updating) note(stringResource(DesignR.string.card_patch_needed), LineIcon.Vector(Icons.Filled.Build), CardColors.Patch)
    if (cell.incompatible) note(stringResource(DesignR.string.card_incompatible), LineIcon.Vector(Icons.Filled.PriorityHigh), CardColors.Problem)
    else if (cell.attention && !cell.patchToApply) note(stringResource(DesignR.string.card_problem), LineIcon.Vector(Icons.Filled.PriorityHigh), CardColors.Problem)
    if (cell.question) note(stringResource(DesignR.string.card_question), LineIcon.Vector(Icons.Filled.QuestionMark), CardColors.Info)
    if (cell.updatable && running == null) note(stringResource(DesignR.string.card_update_ready), LineIcon.Vector(Icons.Rounded.Download), CardColors.Ready)
    if (running?.stage == RunningStage.CHOICE) {
        note(stringResource(DesignR.string.card_choice_needed), LineIcon.Vector(Icons.Filled.QuestionMark), CardColors.Info)
    } else if (running != null || cell.updating) {
        val percent = running?.percent
        val words = when {
            installed && percent != null -> stringResource(DesignR.string.card_updating_percent, percent)
            installed -> stringResource(DesignR.string.card_updating)
            percent != null -> stringResource(DesignR.string.card_installing_percent, percent)
            else -> stringResource(DesignR.string.card_installing)
        }
        note(words, LineIcon.Spinner, CardColors.Ready)
    }
    lines.add(verdictLine(cell.compat, details.deviceKind))
    if (info.achievements > 0) {
        note(stringResource(R.string.library_card_achievements, info.unlocked, info.achievements), LineIcon.Vector(Icons.Filled.EmojiEvents), CardColors.Gold)
    }
    note(lastPlayedWords(game, cell.playedAt, info.playedMinutes, installed), LineIcon.Vector(Icons.Filled.Schedule), CardColors.Neutral)
    return lines
}

/** "2 hr. ago · 4 h 12", or "Never played" with the room the game takes when it is not on the device. */
@Composable
private fun lastPlayedWords(game: Game, playedAt: Long?, minutes: Int, installed: Boolean): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val first = playedAt?.let { remember(it, locale) { timeAgo(it, System.currentTimeMillis(), ULocale.forLocale(locale), short = true) } }
    val time = if (minutes > 0) durationText(minutes) else null
    if (first != null || time != null) return listOfNotNull(first, time).joinToString(" \u00b7 ")
    val never = stringResource(R.string.library_card_never_played)
    val size = game.androidBuild?.installBytes?.takeIf { !installed }?.let { Formatter.formatShortFileSize(context, it) }
    return listOfNotNull(never, size).joinToString(" \u00b7 ")
}
