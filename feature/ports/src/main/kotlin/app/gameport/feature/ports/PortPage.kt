package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.layout.DetailPage
import app.gameport.core.designsystem.layout.liftedShadow
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Art
import app.gameport.core.ports.PortInstallState
import java.util.Locale

/** How much of the screen's height the artwork covers, as on the page of a game by default. */
private const val ARTWORK_PERCENT = 50

@Composable
internal fun PortPage(ui: PortUi, entry: PortEntry, gameLanguage: String, actions: PortPageActions, signedIn: Boolean) {
    val manifest = entry.manifest
    val language = Locale.getDefault().language
    val focusGame = ui.focus?.let { id -> manifest.data?.sources?.firstOrNull { it.id == id } }
    val focusName = focusGame?.label?.inLanguage(language)?.ifEmpty { null } ?: manifest.name
    val state = ui.install
    val inProgress = state != null && state !is PortInstallState.Failed
    DetailPage(
        title = focusName,
        cover = {
            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).liftedShadow(Dimens.BlockGap)) {
                val shaped = Modifier.fillMaxSize().clip(Shapes.Row)
                if (focusGame != null) {
                    // The page of one game of the port: the cover of that game.
                    GameImage(art = steamCover(focusGame.appId ?: 0), contentDescription = focusName, modifier = shaped)
                } else {
                    manifest.media.cover?.let { GameImage(art = Art(it.url), contentDescription = manifest.name, modifier = shaped) }
                }
            }
        },
        artwork = (manifest.media.hero ?: manifest.media.cover)?.let { Art(it.url) },
        artworkPercent = ARTWORK_PERCENT,
        artworkBehindHeader = signedIn,
        // Room for the back arrow that is over the page of a guest.
        top = { if (!signedIn) Spacer(Modifier.height(TOUCH)) },
        pills = {
            // On the page of a game, the port it is played with.
            if (focusGame != null) GlassChip(stringResource(R.string.game_via, manifest.name))
            CompatibilityChip(entry.compatibility)
            ui.version?.let { GlassChip(stringResource(app.gameport.core.designsystem.R.string.port_version, it)) }
            app.gameport.core.ports.availableVersion(ui.update.appTag, ui.version)?.let { GlassChip(stringResource(app.gameport.core.designsystem.R.string.port_version_available, it)) }
            if (ui.preRelease) GlassChip(stringResource(R.string.port_pre_release), contentColor = PortColors.Warning, accent = PortColors.Warning)
            GlassChip(stringResource(categoryName(manifest.category)))
            manifest.sourcePlatforms.forEach { SourceChip(it) }
        },
        facts = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                Text(manifest.summary.inLanguage(language), style = MaterialTheme.typography.bodyLarge)
                PortFacts(entry)
            }
        },
        banner = {
            if (state != null && inProgress) {
                val hasSteamData = manifest.data?.sources.orEmpty().any { it.type == "steam" }
                PortInstallProgress(state, hasSteamData, actions.onCancel, actions.onReopenConfirmation)
            }
        },
        action = if (inProgress) null else ({ PortMainAction(ui, entry, actions) }),
        notices = { PortBesideActions(ui, entry, gameLanguage, actions, menuInHeader = signedIn) },
    ) {
        PortPlayersCard(installed = ui.installed, version = ui.version)
        ToProvideCard(ui, entry)
        HintsCard(entry)
        PortGames(ui, entry, actions.onGetGame, actions.onImportFolder, actions.onOpenSteam)
        DestinationCard(entry)
        DevicesSection(entry)
        AboutCard(entry)
    }
}
