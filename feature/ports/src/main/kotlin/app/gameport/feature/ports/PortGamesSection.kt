package app.gameport.feature.ports

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Language
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.StateChip
import app.gameport.core.designsystem.theme.PortTeal
import java.util.Locale

private sealed interface FileCard {
    data class Source(val source: DataSource) : FileCard
    data object OwnCopy : FileCard
}

/**
 * The files the port reads, with where each stands: the games of Steam (in the account's library or not, on this device or not), what the player brings, and a card for a
 * copy that does not come from Steam. A port that needs nothing says so.
 */
@Composable
internal fun PortFiles(ui: PortUi, entry: PortEntry, gameLanguage: String, actions: PortPageActions) {
    val data = entry.manifest.data
    val sources = data?.sources.orEmpty()
    val language = Locale.getDefault().language
    val steam = sources.filter { it.type == "steam" }
    // The page of one game shows it and what it requires; the page of a port shows all its games, or its only one.
    val listed = sources.filter { it.type != "steam" || ui.focus == null || it.id in ui.needed }
    val ready = listed.count { fileStand(it, ui, entry) == FileStand.READY }

    // The folder of a game of the player's own: chosen where it is, whatever else is in it.
    var pickFor by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        pickFor?.let { id -> if (uri != null) actions.onImportFolder(id, uri) }
        pickFor = null
    }
    val pick = { id: String ->
        pickFor = id
        // Without a folder picker on the device, the drop folder is the place.
        runCatching { picker.launch(null) }.onFailure { actions.onImportFolder(id, null) }
        Unit
    }
    var confirm by remember { mutableStateOf<DataSource?>(null) }
    confirm?.let { source ->
        val name = source.label.inLanguage(language).ifEmpty { source.id }
        val extra = source.requires.filter { it !in ui.present }.mapNotNull { id -> sources.firstOrNull { it.id == id }?.label?.inLanguage(language) }
        ConfirmDialog(
            title = stringResource(R.string.port_game_with_title, name),
            text = stringResource(R.string.port_game_with_text, name, extra.joinToString()),
            confirmLabel = stringResource(R.string.port_game_with_confirm),
            confirmIcon = Icons.Filled.Download,
            dismissLabel = stringResource(R.string.port_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = { confirm = null; actions.onGetGame(source.id) },
            onDismiss = { confirm = null },
        )
    }
    var choosing by remember { mutableStateOf(false) }
    val absent = steam.filter { it.id !in ui.present && (ui.focus == null || it.id in ui.needed) }
    if (choosing) OwnCopyDialog(ui, absent, onDismiss = { choosing = false }) { choosing = false; pick(it) }

    val gamesOnly = sources.isNotEmpty() && steam.size == sources.size
    SectionHeader(
        stringResource(if (gamesOnly) R.string.port_games_title else R.string.port_files_title),
        icon = Icons.Outlined.GridView,
        color = PortTeal,
        count = if (listed.isEmpty()) null else "$ready / ${listed.size}",
        progress = if (listed.isEmpty()) 1f else ready.toFloat() / listed.size,
        badge = if (data?.anyOf.orEmpty().isEmpty()) null else ({ StateChip(stringResource(R.string.port_one_enough), PortTeal, outlined = true) }),
        // The language of the voices and texts of the games downloaded from Steam: not while an install runs.
        trailing = if (steam.isEmpty()) null else ({ LanguageButton(gameLanguage, actions.onGameLanguage, 32.dp, enabled = ui.install == null) }),
    )
    if (sources.isEmpty()) {
        NothingToProvide()
        return
    }
    val cards = listed.map<DataSource, FileCard> { FileCard.Source(it) } + if (absent.isNotEmpty()) listOf(FileCard.OwnCopy) else emptyList()
    CardColumns(cards, minCardWidth = 340.dp, maxColumns = 3) { card, modifier ->
        when (card) {
            is FileCard.Source -> SourceCard(card.source, ui, entry, modifier, actions.onOpenSteam) {
                // A game that brings another with it is never added without the player knowing.
                if (card.source.requires.all { it in ui.present }) actions.onGetGame(card.source.id) else confirm = card.source
            }
            FileCard.OwnCopy -> OwnCopyCard(ui, several = absent.size > 1, modifier) { absent.singleOrNull()?.let { pick(it.id) } ?: run { choosing = true } }
        }
    }
}
