package app.gameport.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.shell.ShellWindow
import app.gameport.core.designsystem.theme.LocalGlassTransparency
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glassControlFill
import app.gameport.core.model.Game

/** What the actions menu of a cover does. The library's buttons and this menu share them. */
internal class GameMenuActions(
    val onOpen: (Int) -> Unit = {},
    val onPlay: (Game) -> Unit = {},
    val onSettings: (Int) -> Unit = {},
    val onToggleFavorite: (Int) -> Unit = {},
    val onUpdate: (Game) -> Unit = {},
    val onRepatch: (Int) -> Unit = {},
    val onHide: (Int) -> Unit = {},
)

/**
 * The actions of a game, opened by staying pressed on its cover, in a window of the app. Hiding only concerns GamePort's library,
 * which the note says; the hidden games are listed again in the settings.
 */
@Composable
internal fun GameMenu(
    game: Game,
    installed: Boolean,
    hasUpdate: Boolean,
    needsAttention: Boolean,
    favorite: Boolean,
    actions: GameMenuActions,
    onDismiss: () -> Unit,
) {
    fun entry(icon: ImageVector, label: Int, kind: ButtonKind = ButtonKind.SECONDARY, action: () -> Unit) =
        Entry(icon, label, kind) {
            onDismiss()
            action()
        }
    // Two on a line, the one that takes the game out of sight alone on the last.
    val entries = buildList {
        if (installed) add(entry(Icons.Filled.PlayArrow, R.string.menu_play, ButtonKind.PRIMARY) { actions.onPlay(game) })
        // What the cover's marks announce comes right after.
        if (installed && hasUpdate) add(entry(Icons.Filled.Download, R.string.menu_update) { actions.onUpdate(game) })
        if (installed && needsAttention) add(entry(Icons.Filled.Build, R.string.menu_repatch, ButtonKind.ATTENTION) { actions.onRepatch(game.appId) })
        add(entry(Icons.AutoMirrored.Filled.OpenInNew, R.string.menu_open) { actions.onOpen(game.appId) })
        if (installed) add(entry(Icons.Filled.Settings, R.string.menu_settings) { actions.onSettings(game.appId) })
        add(entry(if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (favorite) R.string.menu_unfavorite else R.string.menu_favorite) { actions.onToggleFavorite(game.appId) })
    }
    val hide = entry(Icons.Filled.VisibilityOff, R.string.menu_hide) { actions.onHide(game.appId) }
    ShellWindow(open = true, onDismiss = onDismiss) {
        Box(Modifier.size(44.dp).clip(Shapes.Card).background(glassControlFill(LocalGlassTransparency.current)), Alignment.Center) {
            Icon(Icons.Filled.MoreHoriz, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Text(game.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
        Text(stringResource(R.string.menu_hide_note), style = MaterialTheme.typography.bodySmall)
        entries.chunked(2).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { EntryButton(it, Modifier.weight(1f)) }
            }
        }
        EntryButton(hide, Modifier.fillMaxWidth())
    }
}

private class Entry(val icon: ImageVector, val label: Int, val kind: ButtonKind, val onClick: () -> Unit)

@Composable
private fun EntryButton(entry: Entry, modifier: Modifier) {
    PillButton(stringResource(entry.label), entry.icon, entry.onClick, modifier, kind = entry.kind)
}
