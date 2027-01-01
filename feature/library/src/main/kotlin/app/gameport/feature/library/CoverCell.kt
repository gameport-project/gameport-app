package app.gameport.feature.library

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
import app.gameport.core.model.InstallState
import app.gameport.core.designsystem.R as DesignR

/** What a cover of the library can ask for. */
internal class CoverActions(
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
internal fun coverActions(viewModel: LibraryViewModel, onOpen: (Int) -> Unit, onPlay: (Game) -> Unit, onMenu: (Game) -> Unit, onHighlight: (Int) -> Unit) =
    CoverActions(onOpen, onMenu, onPlay, onHighlight, viewModel::onInstall, viewModel::onCancel, viewModel::onUpdate, viewModel::onRepatch, viewModel::installNeedsPage)

/** A cover of [game] with what the state says of it. */
@Composable
internal fun CoverCell(game: Game, state: LibraryUiState.Content, actions: CoverActions, modifier: Modifier = Modifier) {
    val display = state.appearance
    val appId = game.appId
    val running = state.running[appId]?.takeIf { it !is InstallState.Failed }
    val download = (running as? InstallState.Downloading)?.progress ?: state.downloading[appId]?.let { it / 100f }
    val work = when {
        download != null -> CardWork(download)
        running != null -> CardWork((running as? InstallState.Installing)?.progress?.takeIf { it > 0f })
        else -> null
    }
    LibraryCoverCard(
        game = game,
        onClick = { actions.onOpen(appId) },
        onLongClick = { actions.onMenu(game) },
        compat = state.compat[appId],
        work = work,
        showName = display.coverTitles,
        hoverFace = display.heroBanner,
        actions = coverButtons(game, state, actions, running),
        onHighlightChanged = { active -> if (active) actions.onHighlight(appId) },
        modifier = modifier,
    ) { coverLines(game, state, download, running != null) }
}

/** Cancel while something runs, else Play (with the patch or the update beside it) or Install. */
@Composable
private fun coverButtons(game: Game, state: LibraryUiState.Content, actions: CoverActions, running: InstallState?): List<CardAction> {
    val appId = game.appId
    if (running != null) {
        // As on the game's page, nothing can be given up while it is being patched or finished.
        if (running is InstallState.Patching || running is InstallState.Finishing) return emptyList()
        return listOf(CardAction(stringResource(DesignR.string.card_cancel), Icons.Filled.Close) { actions.onCancel(appId) })
    }
    if (appId !in state.installedIds) {
        val install = stringResource(DesignR.string.card_install)
        return listOf(CardAction(install, Icons.Filled.Download) {
            val pageFirst = state.running[appId] is InstallState.Failed || state.compat[appId] == CompatLevel.FAILS || appId in state.incompatibleIds || actions.installNeedsPage(game)
            if (pageFirst) actions.onOpen(appId) else actions.onInstall(game)
        })
    }
    val play = CardAction(stringResource(R.string.library_play), Icons.Filled.PlayArrow) { actions.onPlay(game) }
    val second = when {
        appId in state.patchToApply -> CardAction(stringResource(DesignR.string.card_patch), Icons.Filled.Build, CardButtonKind.PATCH) { actions.onRepatch(appId) }
        appId in state.updatable -> CardAction(stringResource(DesignR.string.card_update), Icons.Rounded.Download, CardButtonKind.UPDATE) { actions.onUpdate(game) }
        else -> null
    }
    return listOfNotNull(play, second)
}

/** What waits for the player, what players say, the achievements, then when it was last played and for how long. Nothing is asked of Steam. */
@Composable
private fun coverLines(game: Game, state: LibraryUiState.Content, download: Float?, running: Boolean, details: ResumeViewModel = hiltViewModel()): List<CardLine> {
    val appId = game.appId
    val installed = appId in state.installedIds
    val info by remember(appId) { details.observe(appId) }.collectAsStateWithLifecycle(ResumeInfo())
    val lines = mutableListOf<CardLine>()
    fun note(text: String, icon: LineIcon, tint: androidx.compose.ui.graphics.Color) = lines.add(CardLine(text, icon, tint))
    if (appId in state.patchToApply) note(stringResource(DesignR.string.card_patch_needed), LineIcon.Vector(Icons.Filled.Build), CardColors.Patch)
    if (appId in state.incompatibleIds) note(stringResource(DesignR.string.card_incompatible), LineIcon.Vector(Icons.Filled.PriorityHigh), CardColors.Problem)
    else if (appId in state.attention && appId !in state.patchToApply) note(stringResource(DesignR.string.card_problem), LineIcon.Vector(Icons.Filled.PriorityHigh), CardColors.Problem)
    if (appId in state.questions) note(stringResource(DesignR.string.card_question), LineIcon.Vector(Icons.Filled.QuestionMark), CardColors.Info)
    if (appId in state.updatable && !running) note(stringResource(DesignR.string.card_update_ready), LineIcon.Vector(Icons.Rounded.Download), CardColors.Ready)
    if (running || appId in state.updating || download != null) {
        val percent = download?.let { (it * 100).toInt() }
        val words = when {
            installed && percent != null -> stringResource(DesignR.string.card_updating_percent, percent)
            installed -> stringResource(DesignR.string.card_updating)
            percent != null -> stringResource(DesignR.string.card_installing_percent, percent)
            else -> stringResource(DesignR.string.card_installing)
        }
        note(words, LineIcon.Spinner, CardColors.Ready)
    }
    lines.add(verdictLine(state.compat[appId], details.deviceKind))
    if (info.achievements > 0) {
        note(stringResource(R.string.library_card_achievements, info.unlocked, info.achievements), LineIcon.Vector(Icons.Filled.EmojiEvents), CardColors.Gold)
    }
    note(lastPlayedWords(game, state.playedAt[appId], info.playedMinutes, installed), LineIcon.Vector(Icons.Filled.Schedule), CardColors.Neutral)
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
