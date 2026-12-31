package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import java.util.Locale

/** One game of Steam the port reads: its cover, what it needs, where it stands, and what can be done about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SteamGameCard(
    source: DataSource,
    ui: PortUi,
    all: List<DataSource>,
    showButton: Boolean,
    modifier: Modifier,
    onOpenSteam: (Int) -> Unit,
    onPickFolder: () -> Unit,
    onGet: () -> Unit,
) {
    val language = Locale.getDefault().language
    val name = source.label.inLanguage(language).ifEmpty { source.id }
    val present = source.id in ui.present
    val owned = source.appId?.let { ui.owned[it] }
    val lacking = ui.lacking[source.id]
    // What it needs and is not on the device yet comes with it: the button says so rather than surprise.
    val needs = source.requires.filter { it !in ui.present }.mapNotNull { id -> all.firstOrNull { it.id == id }?.label?.inLanguage(language) }
    GlassCard(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CoverThumb(steamCover(source.appId ?: 0), width = 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                if (!present && lacking != null) {
                    val other = lacking.alsoIn?.label?.inLanguage(language)
                    Text(
                        stringResource(R.string.port_game_lacks, lacking.file) + if (other != null) " " + stringResource(app.gameport.core.designsystem.R.string.port_error_incomplete_also, other) else "",
                        style = MaterialTheme.typography.bodySmall, color = PortColors.Warning,
                    )
                }
                if (!present) source.help.inLanguage(language).takeIf { it.isNotEmpty() }?.let { Quiet(it) }
                if (needs.isNotEmpty()) Quiet(stringResource(R.string.port_game_needs, needs.joinToString()))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GameState(present, hasUpdate = source.id in ui.update.games, voicesOnly = source.id in ui.update.voices, owned = owned, origin = ui.origins[source.id])
                }
            }
        }
        if (!present) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showButton) WordsButton(if (needs.isEmpty()) stringResource(R.string.port_game_get) else stringResource(R.string.port_game_get_with, needs.joinToString()), onGet)
                // Files of the player's own: the folder where they are.
                CircleButton(Icons.Filled.FolderOpen, stringResource(R.string.port_pick_folder), onPickFolder, Modifier.focusRing(Shapes.Pill), size = TOUCH)
                // Not owned: the page of the game on Steam, to get it.
                val appId = source.appId
                if (owned == false && appId != null) {
                    CircleButton(SteamIcon, stringResource(R.string.game_open_steam), { onOpenSteam(appId) }, Modifier.focusRing(Shapes.Pill), size = TOUCH)
                }
            }
        }
    }
}

/** The labels that say whether the game is on this device, where it came from, and whether the account has it. */
@Composable
private fun GameState(present: Boolean, hasUpdate: Boolean, voicesOnly: Boolean, owned: Boolean?, origin: String?) {
    if (present && hasUpdate) {
        GlassChip(stringResource(if (voicesOnly) R.string.game_state_voices else R.string.game_state_update), contentColor = PortColors.Verified, accent = PortColors.Verified)
    } else if (present) {
        GlassChip(
            stringResource(R.string.game_state_installed), contentColor = PortColors.Verified, accent = PortColors.Verified,
            leading = { Icon(Icons.Filled.Check, contentDescription = null, tint = PortColors.Verified, modifier = Modifier.size(16.dp)) },
        )
        // Where it came from: Steam, or the files of the player.
        when (origin) {
            "steam" -> GlassChip(stringResource(R.string.game_origin_steam), leading = { Icon(SteamIcon, contentDescription = null, modifier = Modifier.size(16.dp)) })
            "manual" -> GlassChip(stringResource(R.string.game_origin_manual), leading = { Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) })
            else -> Unit
        }
    } else {
        GlassChip(stringResource(R.string.game_state_missing))
        // Not on the device: does the account have it? The family's library counts.
        when (owned) {
            true -> GlassChip(stringResource(R.string.game_owned), contentColor = PortColors.Verified, accent = PortColors.Verified)
            false -> GlassChip(
                stringResource(R.string.game_not_owned), contentColor = PortColors.Warning, accent = PortColors.Warning,
                leading = { Icon(Icons.Filled.Warning, contentDescription = null, tint = PortColors.Warning, modifier = Modifier.size(16.dp)) },
            )
            null -> Unit
        }
    }
}

/** A download button whose words go to a second line instead of being cut: the games it brings with it can be long to name. */
@Composable
private fun WordsButton(label: String, onClick: () -> Unit) {
    GlassButton(onClick = onClick, modifier = Modifier.heightIn(min = TOUCH).focusRing(Shapes.Pill)) {
        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, Modifier.padding(start = 8.dp))
    }
}
