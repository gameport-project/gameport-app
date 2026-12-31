package app.gameport.feature.ports

import app.gameport.core.designsystem.component.CoverChip
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.StoreItem
import app.gameport.core.catalog.inLanguage
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.ReadyBadge
import app.gameport.core.model.Art
import app.gameport.core.model.SteamImages
import java.util.Locale

/** The cover of one game on Steam, with the header of the game where it has no portrait. */
internal fun steamCover(appId: Int): Art = Art(SteamImages.asset(appId, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(appId, "header.jpg")))

/**
 * A port in the store: its cover, the same portrait shape as every cover of the library, with where its files come from on it. The pictures
 * the catalog carries already have the name on them; the capsule of one game of a port with several gets it from the card.
 */
@Composable
internal fun PortCover(item: StoreItem, ready: Boolean, onOpen: () -> Unit) {
    val entry = item.entry
    val game = item.game
    val cover = entry.manifest.media.cover
    val name = game?.name?.inLanguage(Locale.getDefault().language) ?: entry.manifest.name
    val written = game == null && cover != null
    CoverCard(
        art = if (game != null) steamCover(game.appId) else Art(cover?.url.orEmpty()),
        name = if (written) "" else name,
        onClick = onOpen,
        // The card says nothing of its picture: the name is given to who cannot see it.
        modifier = if (written) Modifier.semantics { contentDescription = name } else Modifier,
        // Where the files come from, at the top: the name is at the bottom of the cover, and the two never meet.
        topStart = {
            if (game != null) CoverChip(platformName(game.platform), accent = sourceColor(game.platform), contentColor = sourceColor(game.platform)) else entry.manifest.sourcePlatforms.forEach { CoverChip(platformName(it), accent = sourceColor(it), contentColor = sourceColor(it)) }
            if (game != null) CoverChip(stringResource(R.string.game_via, entry.manifest.name))
        },
        // One mark only: it can be played. A port installed without its game says nothing.
        topEnd = { if (ready) ReadyBadge(size = 18.dp) },
    )
}
