package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.NotificationBell
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.shell.HeaderActions
import app.gameport.core.designsystem.shell.TourHelpButton
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.TourKind

/** From this width the header has room for the tools of the game beside those of the app; under it they are a row at the top of the page. */
private val HEADER_TOOLS_MIN_WIDTH = 1000.dp

/** What the tools of the page do, and what they say about the notifications. */
internal class GameToolsState(
    val noteCount: Int,
    val bellClick: () -> Unit,
    /** Where the middle of the bell is across the window. */
    val bellPlaced: (Float) -> Unit,
    val openMenu: () -> Unit,
)

/** Puts the tools in the header when it has room for them, and says whether it did. */
@Composable
internal fun GameHeaderTools(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, tools: GameToolsState): Boolean {
    val inHeader = windowSize().width >= HEADER_TOOLS_MIN_WIDTH
    if (inHeader) HeaderActions { ToolButtons(content, flags, side, actions, tools) }
    return inHeader
}

/** The same tools at the top of the page, on a second line when a narrow window has no room for all of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameToolsRow(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, tools: GameToolsState) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        ToolButtons(content, flags, side, actions, tools)
    }
}

/** The performance shortcut, the bell, the menu, the settings of the game and the tour. */
@Composable
private fun ToolButtons(content: GameUiState.Content, flags: GameFlags, side: GameSide, actions: GameActions, tools: GameToolsState) {
    val compact = windowSize().compact
    // The image size or the frame rate was changed for this game: the Performance page is one tap away, its icon in the page's colour for it.
    val resolution = content.performanceResolution
    val refresh = content.performanceRefresh
    val sharpening = content.performanceSharpening
    if ((resolution != 0 || refresh != 0 || sharpening != null) && content.performanceDevice && content.vrDevice && content.game.androidBuild?.isVr != false && flags.installed && !flags.gone) {
        PerformanceShortcut(resolution, content.performanceSizes, refresh, actions.onOpenPerformance, !flags.busy, sharpening = sharpening?.let { sharpeningWords(it, content.performanceSharpenArea) }, run = side.report.lastRun?.stats)
    }
    if (tools.noteCount > 0) {
        NotificationBell(
            count = tools.noteCount,
            onClick = tools.bellClick,
            contentDescription = stringResource(R.string.game_notifications_title),
            modifier = Modifier.tourTarget(TourIds.GAME_NOTES).onGloballyPositioned { tools.bellPlaced(it.positionInRoot().x + it.size.width / 2f) },
        )
    }
    // Opens the menu of the game. The steps of the tour that point at the buttons inside it point here.
    Box(Modifier.tourTarget(TourIds.GAME_MENU)) {
        if (compact) CircleButton(Icons.Filled.Menu, stringResource(R.string.game_actions), tools.openMenu)
        else PillButton(stringResource(R.string.game_actions), Icons.Filled.Menu, tools.openMenu)
    }
    CircleButton(Icons.Filled.Settings, stringResource(R.string.game_settings_title), actions.onOpenSettings, Modifier.tourTarget(TourIds.GAME_SETTINGS), enabled = !flags.busy)
    TourHelpButton(TourKind.GAME, Modifier.size(Dimens.Control))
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
