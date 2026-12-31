package app.gameport.feature.ports

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.SectionHeader
import java.util.Locale

/**
 * The games the page needs, with where each stands: on this device or not, and whether the Steam account has it, the family's library
 * included, with a link to its page on Steam when it does not. A port that plays several games lists them all, each with its own button, when
 * the page is not about one of them. What the player brings (a ROM, a folder) is listed after, as it is not downloaded.
 */
@Composable
internal fun PortGames(ui: PortUi, entry: PortEntry, onGet: (String) -> Unit, onImport: (String, Uri?) -> Unit, onOpenSteam: (Int) -> Unit) {
    // The folder of a game of the player's own: chosen where it is, whatever else is in it.
    var pickFor by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        pickFor?.let { id -> if (uri != null) onImport(id, uri) }
        pickFor = null
    }
    val data = entry.manifest.data ?: return
    val language = Locale.getDefault().language
    val steam = data.sources.filter { it.type == "steam" }
    val yours = data.sources.filter { it.type != "steam" }
    var confirm by remember { mutableStateOf<DataSource?>(null) }
    confirm?.let { source ->
        val name = source.label.inLanguage(language).ifEmpty { source.id }
        val extra = source.requires.filter { it !in ui.present }.mapNotNull { id -> data.sources.firstOrNull { it.id == id }?.label?.inLanguage(language) }
        ConfirmDialog(
            title = stringResource(R.string.port_game_with_title, name),
            text = stringResource(R.string.port_game_with_text, name, extra.joinToString()),
            confirmLabel = stringResource(R.string.port_game_with_confirm),
            confirmIcon = Icons.Filled.Download,
            dismissLabel = stringResource(R.string.port_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { confirm = null; onGet(source.id) },
            onDismiss = { confirm = null },
        )
    }
    // The page of one game shows it and what it requires; the page of a port shows all its games, or its only one.
    val listed = if (ui.focus != null) steam.filter { it.id in ui.needed } else steam
    // With several games and no focus each has its own button; elsewhere the big button of the page does it all.
    val buttons = ui.focus == null && steam.size > 1
    if (listed.isEmpty() && yours.isEmpty()) return
    SectionHeader(stringResource(R.string.port_games_title))
    if (listed.isNotEmpty()) CardColumns(listed, minCardWidth = 320.dp) { source, modifier ->
        SteamGameCard(
            source, ui, data.sources, showButton = buttons, modifier = modifier, onOpenSteam = onOpenSteam,
            onPickFolder = {
                pickFor = source.id
                // Without a folder picker on the device, the drop folder is the place.
                runCatching { picker.launch(null) }.onFailure { onImport(source.id, null) }
            },
        ) {
            // A game that brings another with it is never added without the player knowing.
            if (source.requires.all { it in ui.present }) onGet(source.id) else confirm = source
        }
    }
    if (yours.isNotEmpty()) CardColumns(yours, minCardWidth = 320.dp) { source, modifier ->
        GlassCard(modifier) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SourceChip(source.platform)
                Column {
                    Text(source.label.inLanguage(language).ifEmpty { source.id }, style = MaterialTheme.typography.bodyLarge)
                    val kind = stringResource(if (source.type == "user-file") R.string.source_file else R.string.source_folder)
                    Quiet(kind + if (source.required) "" else " · " + stringResource(R.string.source_optional))
                }
            }
            source.help.inLanguage(language).takeIf { it.isNotEmpty() }?.let { Quiet(it) }
        }
    }
    if (steam.any { it.id !in ui.present }) {
        PortCard(stringResource(R.string.port_manual_title)) { Quiet(stringResource(R.string.port_manual_text, ui.dropFolder)) }
    }
    if (data.anyOf.isNotEmpty()) Quiet(stringResource(R.string.port_any_of))
}
