package app.gameport.feature.library

import app.gameport.core.model.PillSize
import app.gameport.core.designsystem.component.CoverPanel
import app.gameport.core.designsystem.component.CoverAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Schedule
import app.gameport.core.designsystem.component.durationText
import app.gameport.core.designsystem.theme.AchievementGold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.gameport.core.designsystem.component.CoverState
import app.gameport.core.model.Game

/** A cover of [game] with every mark the state gives it, with the panel that starts it or opens its page. */
@Composable
internal fun CoverCell(
    game: Game,
    state: LibraryUiState.Content,
    onGameClick: (Int) -> Unit,
    onMenu: (Game) -> Unit,
    onPlay: (Game) -> Unit,
    onHighlight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val display = state.appearance
    LibraryCoverCard(
        game = game,
        onClick = { onGameClick(game.appId) },
        onLongClick = { onMenu(game) },
        needsAttention = game.appId in state.attention,
        needsPatch = game.appId in state.patchToApply,
        hasQuestion = game.appId in state.questions,
        hasUpdate = game.appId in state.updatable,
        isUpdating = game.appId in state.updating,
        compat = state.compat[game.appId],
        state = coverState(game.appId, state),
        showTitle = display.coverTitles,
        favorite = game.appId in state.favoriteIds,
        hover = display.hoverAnimation,
        panel = if (display.heroBanner) ({ GamePanel(game, game.appId in state.installedIds, display.pillSize, onPlay, onGameClick) }) else null,
        onHighlightChanged = { active -> if (active) onHighlight(game.appId) },
        modifier = modifier,
    )
}

/** The one thing the foot of a cover says: a download first, then what keeps the game from playing well, then whether it is here. */
internal fun coverState(appId: Int, state: LibraryUiState.Content): CoverState = when {
    appId in state.incompatibleIds -> CoverState.Incompatible
    state.downloading[appId] != null -> CoverState.Downloading(state.downloading.getValue(appId))
    appId in state.patchToApply -> CoverState.Patch
    appId in state.updatable -> CoverState.Update
    appId in state.installedIds -> CoverState.Installed
    else -> CoverState.NotInstalled
}

/** The name of a game, the time played and its achievements, over a button that starts it, or opens its page when it is not on the device. */
@Composable
private fun GamePanel(game: Game, installed: Boolean, size: PillSize, onPlay: (Game) -> Unit, onGameClick: (Int) -> Unit, resume: ResumeViewModel = hiltViewModel()) {
    // Asked only while the panel is shown.
    val info by remember(game.appId) { resume.observe(game.appId) }.collectAsStateWithLifecycle(ResumeInfo())
    val action = if (installed) CoverAction(stringResource(R.string.library_play), Icons.Filled.PlayArrow) { onPlay(game) }
    else CoverAction(stringResource(R.string.library_see), Icons.Outlined.Info) { onGameClick(game.appId) }
    CoverPanel(game.name, action, size) {
        if (info.playedMinutes > 0) PanelFact(Icons.Outlined.Schedule, durationText(info.playedMinutes))
        if (info.achievements > 0) PanelFact(Icons.Outlined.EmojiEvents, "${info.unlocked} / ${info.achievements}", AchievementGold)
    }
}

@Composable
private fun PanelFact(icon: ImageVector, text: String, tint: Color = Color.White) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}
