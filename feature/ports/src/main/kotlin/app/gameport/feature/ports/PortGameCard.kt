package app.gameport.feature.ports

import app.gameport.core.designsystem.component.card.platformLongName
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.MessageInfo
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.PortTeal
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.WarnAmber
import java.util.Locale

private val BUTTON_HEIGHT = 36.dp

internal enum class FileStand { READY, UPDATE, IN_LIBRARY, NOT_OWNED, ABSENT, TO_PROVIDE, UNSAID }

/** Where one source of files stands. */
internal fun fileStand(source: DataSource, ui: PortUi, entry: PortEntry): FileStand {
    if (source.type == "steam") {
        if (source.id in ui.present) return if (source.id in ui.update.games) FileStand.UPDATE else FileStand.READY
        return when (source.appId?.let { ui.owned[it] }) {
            true -> FileStand.IN_LIBRARY
            false -> FileStand.NOT_OWNED
            null -> FileStand.ABSENT
        }
    }
    if (ui.toProvide.any { it.source.id == source.id }) return FileStand.TO_PROVIDE
    // Only what the port needs is looked for: an optional file, or a choice a game of Steam already satisfies, is not said to be there.
    val data = entry.manifest.data ?: return FileStand.UNSAID
    val looked = if (source.id in data.anyOf) data.anyOf.none { it in ui.present } else source.required
    return if (ui.installed && looked) FileStand.READY else FileStand.UNSAID
}

/** One source of files: its mark, its name, what it is, where it stands, and what can be done about it. */
@Composable
internal fun SourceCard(source: DataSource, ui: PortUi, entry: PortEntry, modifier: Modifier, onOpenSteam: (Int) -> Unit, onGet: () -> Unit) {
    val language = Locale.getDefault().language
    val sources = entry.manifest.data?.sources.orEmpty()
    val steam = source.type == "steam"
    val present = source.id in ui.present
    val stand = fileStand(source, ui, entry)
    val needs = source.requires.mapNotNull { id -> sources.firstOrNull { it.id == id }?.label?.inLanguage(language) }
    val kind = when (source.type) {
        "steam" -> "Steam"
        "user-file" -> stringResource(R.string.port_kind_file)
        else -> stringResource(R.string.port_kind_folder)
    }
    val meta = listOfNotNull(
        kind,
        platformLongName(source.platform),
        if (source.required) null else stringResource(R.string.port_optional),
        if (needs.isEmpty()) null else stringResource(R.string.port_needs_short, needs.joinToString()),
        // Where the files came from: Steam, or the files of the player.
        when (ui.origins[source.id].takeIf { present }) {
            "steam" -> stringResource(R.string.game_origin_steam)
            "manual" -> stringResource(R.string.game_origin_manual)
            else -> null
        },
    ).joinToString(" · ")
    val (words, colour) = when (stand) {
        FileStand.READY -> stringResource(R.string.port_file_ready) to OkGreen
        FileStand.UPDATE -> stringResource(if (source.id in ui.update.voices) R.string.game_state_voices else R.string.game_state_update) to MessageInfo
        FileStand.IN_LIBRARY -> stringResource(R.string.game_owned) to OkGreen
        FileStand.NOT_OWNED -> stringResource(R.string.game_not_owned) to WarnAmber
        FileStand.ABSENT -> stringResource(R.string.game_state_missing) to MaterialTheme.colorScheme.onSurfaceVariant
        FileStand.TO_PROVIDE -> stringResource(R.string.port_file_to_provide) to WarnAmber
        FileStand.UNSAID -> null to Color.Unspecified
    }
    val lacking = ui.lacking[source.id]?.takeIf { !present }
    FileCardFrame(
        modifier,
        icon = if (steam) Icons.Outlined.Cloud else if (source.type == "user-file") Icons.Outlined.InsertDriveFile else Icons.Outlined.Folder,
        tint = if (steam) MessageInfo else PortTeal,
        name = source.label.inLanguage(language).ifEmpty { source.id },
        meta = meta,
        words = {
            if (lacking != null) {
                val other = lacking.alsoIn?.label?.inLanguage(language)
                Small(
                    stringResource(R.string.port_game_lacks, lacking.file) + if (other != null) " " + stringResource(app.gameport.core.designsystem.R.string.port_error_incomplete_also, other) else "",
                    WarnAmber,
                )
            }
            if (!present) source.help.inLanguage(language).takeIf { it.isNotEmpty() }?.let { Small(it) }
            if (words != null) Text(words, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = colour)
        },
        actions = if (!steam || present) null else ({
            val appId = source.appId
            // Not owned: the page of the game on Steam, to get it.
            if (stand == FileStand.NOT_OWNED && appId != null) CircleButton(SteamIcon, stringResource(R.string.game_open_steam), { onOpenSteam(appId) }, size = BUTTON_HEIGHT)
            // The one the port waits for stands out once the port is there.
            val wanted = ui.installed && source.id in ui.needed
            PillButton(if (needs.isEmpty()) stringResource(R.string.port_game_get) else stringResource(R.string.port_game_get_with, needs.joinToString()), Icons.Filled.Download, onGet, kind = if (wanted) ButtonKind.PRIMARY else ButtonKind.SECONDARY, height = BUTTON_HEIGHT)
        }),
    )
}

/** A copy of a game that does not come from Steam (another launcher, a disc). */
@Composable
internal fun OwnCopyCard(ui: PortUi, several: Boolean, modifier: Modifier, onPick: () -> Unit) {
    FileCardFrame(
        modifier,
        icon = Icons.Outlined.Folder,
        tint = PortTeal,
        name = stringResource(if (several) R.string.port_own_games else R.string.port_own_game),
        meta = stringResource(R.string.port_own_text) + if (ui.dropFolder.isEmpty()) "" else " " + stringResource(R.string.port_own_drop, ui.dropFolder),
        actions = { PillButton(stringResource(R.string.port_pick_folder_short), Icons.Outlined.FolderOpen, onPick, height = BUTTON_HEIGHT) },
    )
}

/** What a port that already holds everything shows. */
@Composable
internal fun NothingToProvide() {
    GlassCard(padding = PaddingValues(20.dp), modifier = Modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = OkGreen, modifier = Modifier.size(20.dp))
            Column {
                Text(stringResource(R.string.port_nothing_title), style = MaterialTheme.typography.titleSmall)
                Small(stringResource(R.string.port_nothing_text))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileCardFrame(
    modifier: Modifier,
    icon: ImageVector,
    tint: Color,
    name: String,
    meta: String,
    words: @Composable () -> Unit = {},
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    GlassCard(modifier, padding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(54.dp).clip(Shapes.Cover).background(tint.copy(alpha = 0.18f)), Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    Small(meta)
                    words()
                }
            }
            // Under the words, never beside them: a long label such as "install with..." would squeeze them into a column.
            if (actions != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

@Composable
private fun Small(text: String, colour: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(text, style = MaterialTheme.typography.bodySmall, color = colour)
