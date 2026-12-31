package app.gameport.feature.ports

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.StoreItem
import app.gameport.core.catalog.inLanguage
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.StateChip
import app.gameport.core.designsystem.theme.InkMuted
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.WarnAmber
import app.gameport.core.model.Art
import app.gameport.core.model.SteamImages
import java.util.Locale

/** The cover of one game on Steam, with the header of the game where it has no portrait. */
internal fun steamCover(appId: Int): Art = Art(SteamImages.asset(appId, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(appId, "header.jpg")))

/**
 * A port in the store: its cover, the same portrait shape as every cover of the library, and under it where it stands. The pictures the catalog carries already have the name
 * on them; the capsule of one game of a port with several gets it from the card.
 */
@Composable
internal fun PortCover(item: StoreItem, ready: Boolean, installed: Boolean, onOpen: () -> Unit) {
    val manifest = item.entry.manifest
    val game = item.game
    val cover = manifest.media.cover
    val name = game?.name?.inLanguage(Locale.getDefault().language) ?: manifest.name
    val written = game == null && cover != null
    CoverCard(
        art = if (game != null) steamCover(game.appId) else Art(cover?.url.orEmpty()),
        name = if (written) "" else name,
        onClick = onOpen,
        // The card says nothing of its picture: the name is given to who cannot see it.
        modifier = if (written) Modifier.semantics { contentDescription = name } else Modifier,
        // Where the files come from, in the color of the brand. The footer of a game that is ready no longer says the port, so the picture does.
        topStart = {
            val platforms = if (game != null) listOf(game.platform) else manifest.sourcePlatforms
            platforms.forEach { CoverChip(platformName(it), accent = sourceColor(it), contentColor = sourceColor(it)) }
            if (game != null && ready) CoverChip(stringResource(R.string.game_via, manifest.name))
        },
        // A game of a port is playable with it or not; the port itself is installed or not.
        footer = { CardState(manifest, game = game != null, done = if (game != null) ready else installed) },
    )
}

@Composable
private fun CardState(manifest: PortManifest, game: Boolean, done: Boolean) {
    when {
        done -> StateChip(stringResource(R.string.port_state_installed), OkGreen, icon = Icons.Filled.Check)
        // The page of one game says the port it is played with.
        game -> StateChip(stringResource(R.string.game_via, manifest.name), InkMuted, icon = Icons.Outlined.Power)
        manifest.status != RELEASED -> StateChip(stringResource(statusName(manifest.status)), WarnAmber, icon = Icons.Outlined.Warning)
        else -> StateChip(stringResource(categoryName(manifest.category)), InkMuted, icon = Icons.Outlined.Power)
    }
}

internal const val RELEASED = "released"

internal fun statusName(status: String): Int = when (status) {
    RELEASED -> R.string.port_status_released
    "beta" -> R.string.port_status_beta
    else -> R.string.port_status_experimental
}
