package app.gameport.feature.game

import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.draw.alpha
import app.gameport.core.designsystem.shell.HeaderButton
import app.gameport.core.designsystem.shell.HeaderPill
import app.gameport.core.designsystem.shell.headerButtonSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.NotificationBell
import app.gameport.core.designsystem.shell.HeaderActions
import app.gameport.core.designsystem.shell.TourHelpButton
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.model.TourKind

/** What the tools of the page do, and what they say about the notifications. */
internal class GameToolsState(
    val noteCount: Int,
    val bellClick: () -> Unit,
    /** Says where the bell stands, for the arrow of its window. */
    val bellAnchor: Modifier,
    val openMenu: () -> Unit,
)

/** Puts the tools of the game in the header. */
@Composable
internal fun GameHeaderTools(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, tools: GameToolsState) {
    HeaderActions { ToolButtons(content, flags, side, actions, tools) }
}

/** The performance shortcut, the bell, the menu, the settings of the game and the tour. */
@Composable
private fun ToolButtons(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, tools: GameToolsState) {
    // The image size or the frame rate was changed for this game: the Performance page is one tap away, its icon in the page's colour for it.
    val resolution = content.performanceResolution
    val refresh = content.performanceRefresh
    val sharpening = content.performanceSharpening
    if ((resolution != 0 || refresh != 0 || sharpening != null) && content.performanceDevice && content.vrDevice && content.game.androidBuild?.isVr != false && flags.installed && !flags.gone) {
        PerformanceShortcut(resolution, content.performanceSizes, refresh, actions.onOpenPerformance, !flags.busy, sharpening = sharpening?.let { sharpeningWords(it, content.performanceSharpenArea) }, run = side.report.lastRun?.stats)
    }
    GameMainTools(
        noteCount = tools.noteCount,
        onNotes = tools.bellClick,
        onMenu = tools.openMenu,
        onSettings = { if (!flags.busy) actions.onOpenSettings() },
        notesAnchor = tools.bellAnchor,
        settingsEnabled = !flags.busy,
    )
    TourHelpButton(TourKind.GAME, Modifier.size(headerButtonSize()))
}

/**
 * The tools every page of a game has, its own and the ones under it: the bell when there are messages, the menu and the settings of the game. [settingsOpen] is the settings
 * page itself.
 */
@Composable
fun GameMainTools(
    noteCount: Int,
    onNotes: () -> Unit,
    onMenu: () -> Unit,
    onSettings: () -> Unit,
    notesAnchor: Modifier = Modifier,
    settingsEnabled: Boolean = true,
    settingsOpen: Boolean = false,
) {
    if (noteCount > 0) {
        NotificationBell(
            count = noteCount,
            onClick = onNotes,
            contentDescription = stringResource(R.string.game_notifications_title),
            modifier = Modifier.tourTarget(TourIds.GAME_NOTES).then(notesAnchor),
        )
    }
    // Opens the menu of the game. The steps of the tour that point at the buttons inside it point here.
    Box(Modifier.tourTarget(TourIds.GAME_MENU)) {
        HeaderPill(Icons.Outlined.Menu, stringResource(R.string.game_actions), onMenu)
    }
    HeaderButton(
        Icons.Outlined.Settings, stringResource(R.string.game_settings_title), onSettings,
        Modifier.tourTarget(TourIds.GAME_SETTINGS).alpha(if (settingsEnabled) 1f else 0.4f), selected = settingsOpen,
    )
}

/** The sharpening of a game as its shortcut says it: "on" where there is no strength, else the strength and the part of the view. */
@Composable
private fun sharpeningWords(level: app.gameport.core.model.Sharpness, area: Int): String {
    if (area == 0) return stringResource(R.string.gameperf_filter_on)
    val strength = stringResource(when (level) {
        app.gameport.core.model.Sharpness.LOW -> R.string.gameperf_sharpness_low
        app.gameport.core.model.Sharpness.HIGH -> R.string.gameperf_sharpness_high
        else -> R.string.gameperf_sharpness_medium
    })
    return stringResource(R.string.gameperf_hover_sharpening, strength, area)
}
