package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.MediaThumbWidth
import app.gameport.core.designsystem.component.NoteLine
import app.gameport.core.designsystem.component.PictureThumbs
import app.gameport.core.designsystem.layout.DetailPage
import app.gameport.core.designsystem.layout.detailCoverWidth
import app.gameport.core.designsystem.layout.liftedShadow
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Art
import app.gameport.core.ports.PortInstallState
import java.util.Locale

/** How much of the screen's height the artwork covers, as on the page of a game by default. */
private const val ARTWORK_PERCENT = 50

private val THUMBS_GAP = 8.dp
private val DESCRIPTION_WIDTH = 900.dp

/** How the files reach the port, in one sentence. */
private fun strategyText(strategy: String): Int = when (strategy) {
    "free-folder" -> R.string.where_free_folder
    "obb-folder" -> R.string.where_obb_folder
    "root-folder" -> R.string.where_root_folder
    "app-picker" -> R.string.where_app_picker
    else -> R.string.where_adb_only
}

@Composable
internal fun PortPage(ui: PortUi, entry: PortEntry, gameLanguage: String, actions: PortPageActions, signedIn: Boolean, players: PortPlayersViewModel = hiltViewModel()) {
    val manifest = entry.manifest
    val language = Locale.getDefault().language
    val focusGame = ui.focus?.let { id -> manifest.data?.sources?.firstOrNull { it.id == id } }
    val focusName = focusGame?.label?.inLanguage(language)?.ifEmpty { null } ?: manifest.name
    val state = ui.install
    // A failure during one of the steps keeps the card of the install; one before them is only a message.
    val panel = state != null && (state !is PortInstallState.Failed || failedStage(state.error) != null)
    val answers by players.ui.collectAsStateWithLifecycle()
    var playersOpen by rememberSaveable { mutableStateOf(false) }
    if (playersOpen) PortPlayersDialog(installed = ui.installed, version = ui.version, onClose = { playersOpen = false }, viewModel = players)

    // Beside the cover: the videos and captures of the port, else its own pictures when the catalog has a wide one. None on the page of one game of a port.
    val videos = manifest.media.videos.filter { it.url.isWeb() && (it.thumbnail.isEmpty() || it.thumbnail.isWeb()) }.map { it.thumbnail to it.url }.takeIf { focusGame == null }.orEmpty()
    val captures = manifest.media.screenshots.map { it.url }.filter { it.isWeb() }.takeIf { focusGame == null }.orEmpty()
    val own = manifest.media.hero?.takeIf { focusGame == null }?.let { listOfNotNull(it, manifest.media.icon, manifest.media.cover).map { file -> file.url } }.orEmpty()
    val pictures = captures.ifEmpty { own }
    val beside = pictures.isNotEmpty() || videos.isNotEmpty()
    val coverWidth = windowSize().detailCoverWidth
    DetailPage(
        title = focusName,
        cover = {
            val cover: @Composable (Modifier) -> Unit = { place ->
                Box(place.aspectRatio(2f / 3f).liftedShadow(Dimens.BlockGap)) {
                    val shaped = Modifier.fillMaxSize().clip(Shapes.Cover)
                    if (focusGame != null) {
                        // The page of one game of the port: the cover of that game.
                        GameImage(art = steamCover(focusGame.appId ?: 0), contentDescription = focusName, modifier = shaped)
                    } else {
                        manifest.media.cover?.let { GameImage(art = Art(it.url), contentDescription = manifest.name, modifier = shaped) }
                    }
                }
            }
            if (!beside) cover(Modifier.fillMaxWidth()) else Row(horizontalArrangement = Arrangement.spacedBy(THUMBS_GAP)) {
                cover(Modifier.width(coverWidth))
                PictureThumbs(pictures, videos = videos)
            }
        },
        picturesWidth = if (!beside) null else coverWidth + THUMBS_GAP + MediaThumbWidth,
        artwork = (manifest.media.hero ?: manifest.media.cover)?.let { Art(it.url) },
        artworkPercent = ARTWORK_PERCENT,
        // Room for the back arrow that is over the page of a guest.
        top = { if (!signedIn) Spacer(Modifier.height(TOUCH)) },
        pills = { PortPills(ui, entry, focusGame != null, onPlayers = { playersOpen = true }, onRepository = actions.onOpenRepository) },
        facts = {
            // What the port is in one sentence, then at length.
            Text(manifest.summary.inLanguage(language), Modifier.widthIn(max = DESCRIPTION_WIDTH), style = MaterialTheme.typography.bodyLarge)
            manifest.description.inLanguage(language).takeIf { it.isNotBlank() }?.let {
                Text(it, Modifier.widthIn(max = DESCRIPTION_WIDTH), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        strip = { PortFacts(ui, entry) },
        banner = { if (state != null && panel) PortInstallProgress(state, ui, entry, actions) },
        action = if (panel) null else ({ PortMainAction(ui, entry, actions) }),
        beside = if (panel) null else portBeside(ui, actions, signedIn),
        notices = { PortMessages(ui, entry, actions, answers, onPlayers = { playersOpen = true }) },
    ) {
        PortFiles(ui, entry, gameLanguage, actions)
        manifest.data?.destination?.let { NoteLine(stringResource(strategyText(it.strategy)), Icons.Outlined.FolderOpen, MaterialTheme.colorScheme.onSurfaceVariant) }
        DevicesSection(entry, ui)
        manifest.media.credit.takeIf { it.isNotEmpty() }?.let {
            Column { Text(it.inLanguage(language), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Only an address of the web is loaded or opened from what a catalog says. */
private fun String.isWeb() = startsWith("https://")
