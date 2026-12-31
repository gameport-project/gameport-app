package app.gameport.feature.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.StateChip
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Art
import app.gameport.core.model.SteamImages

/** The width of the cover of a line of this page. */
internal val COVER_WIDTH = 44.dp

/** The highlight that shows when the name is pointed at reaches this far past the text, on each side. */
private val NAME_BLEED = 8.dp

/** The name of a line: plain text that opens what it names, so it lines up with the rest instead of sitting inside a button. */
@Composable
internal fun WorkTitle(name: String, onClick: () -> Unit) {
    Text(
        name,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.bleed(NAME_BLEED).focusRing(Shapes.Row).clip(Shapes.Row).clickable(onClick = onClick).padding(horizontal = NAME_BLEED, vertical = 2.dp),
    )
}

/** A cover of the line, or its room while there is no picture to show. */
@Composable
internal fun WorkCover(art: Art?) {
    if (art != null) CoverThumb(art, width = COVER_WIDTH) else Box(Modifier.width(COVER_WIDTH).aspectRatio(2f / 3f))
}

/** The cover of a port: that of its Steam game when it has one, else the one of the port. */
@Composable
internal fun PortCover(port: PortDownload) {
    val game = port.game
    WorkCover(
        if (game != null) Art(SteamImages.asset(game.appId, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(game.appId, "header.jpg")))
        else port.manifest.media.cover?.let { Art(it.url) },
    )
}

/** The name a port goes by: its Steam game in the language of the app, else its own. */
internal fun portName(port: PortDownload): String =
    port.game?.name?.inLanguage(java.util.Locale.getDefault().language)?.ifEmpty { null } ?: port.manifest.name

@Composable
internal fun UpdatePill() = StateChip(stringResource(R.string.downloads_update_available), OkGreen, icon = Icons.Filled.Download)

/** What a line says under its name, quieter than the name. */
@Composable
internal fun Quiet(text: String, colour: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(text, style = MaterialTheme.typography.bodySmall, color = colour)

@Composable
internal fun UninstallButton(onClick: () -> Unit) =
    CircleButton(Icons.Filled.Delete, stringResource(R.string.downloads_uninstall), onClick, Modifier, ButtonKind.DESTRUCTIVE)

/**
 * Lets the content (and what is drawn around it, such as a hover highlight) extend [horizontal] past
 * each side of the space it takes in the layout: the text beside it does not move.
 */
private fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val extra = horizontal.roundToPx()
    val wider = if (constraints.hasBoundedWidth) constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + 2 * extra) else constraints
    val placeable = measurable.measure(wider)
    layout((placeable.width - 2 * extra).coerceAtLeast(0), placeable.height) { placeable.place(-extra, 0) }
}
