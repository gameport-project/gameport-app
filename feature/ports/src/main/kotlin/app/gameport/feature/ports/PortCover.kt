package app.gameport.feature.ports

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.catalog.Compatibility
import app.gameport.core.catalog.StoreItem
import app.gameport.core.designsystem.component.card.PortCard
import app.gameport.core.designsystem.component.card.PortCardActions
import app.gameport.core.designsystem.component.card.PortCardModel
import app.gameport.core.model.Art
import app.gameport.core.model.SteamImages
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.cardPlatform
import app.gameport.core.ports.portStanding
import java.util.Locale

/** The cover of one game on Steam, with the header of the game where it has no portrait. */
internal fun steamCover(appId: Int): Art = Art(SteamImages.asset(appId, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(appId, "header.jpg")))

/** The wide picture shown behind the page while this cover is highlighted: the game's own on Steam, else the cover of the port. */
internal fun backdropArt(item: StoreItem): Art? = item.game?.let { Art(SteamImages.asset(it.appId, "library_hero.jpg"), listOf(SteamImages.asset(it.appId, "header.jpg"))) }
    ?: item.entry.manifest.media.cover?.let { Art(it.url) }

/** A port in the store, as its card: what players say, what it is a game of, where it stands, and what can be done with it. */
@Composable
internal fun PortCover(
    item: StoreItem,
    ui: PortsUi,
    onHighlight: () -> Unit,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    viewModel: PortsViewModel = hiltViewModel(),
    players: PortReportsViewModel = hiltViewModel(),
) {
    val manifest = item.entry.manifest
    val game = item.game
    val reports by players.known.collectAsStateWithLifecycle()
    val install = ui.installs[manifest.id]
    PortCard(
        model = PortCardModel(
            art = if (game != null) steamCover(game.appId) else Art(manifest.media.cover?.url.orEmpty()),
            name = coverName(item, Locale.getDefault().language),
            platform = manifest.cardPlatform(),
            standing = portStanding(manifest, game?.sourceId, manifest.id in ui.installed, item.key in ui.ready, manifest.id in ui.updated),
            verified = item.entry.compatibility == Compatibility.VERIFIED,
            reports = reports[manifest.id],
            install = install,
            deviceKind = players.deviceKind,
            // The pictures the catalog carries already have the name on them; the capsule of one game of a port with several gets it from the card.
            nameOnArt = game == null && manifest.media.cover != null,
        ),
        actions = PortCardActions(
            onOpen = onOpen,
            onPlay = onPlay,
            // After a failure, and for a port that cannot be installed from here, the page says why.
            onInstall = { if (install is PortInstallState.Failed || !item.entry.installable) onOpen() else viewModel.onInstall(item) },
            onUpdate = { viewModel.onUpdate(item) },
            onCancel = { viewModel.onCancel(item) },
        ),
        showName = ui.display.coverTitles,
        hoverFace = ui.display.heroBanner,
        onHighlightChanged = { active -> if (active) onHighlight() },
        onDwell = { players.load(manifest.id) },
    )
}

internal const val RELEASED = "released"

internal fun statusName(status: String): Int = when (status) {
    RELEASED -> R.string.port_status_released
    "beta" -> R.string.port_status_beta
    else -> R.string.port_status_experimental
}
