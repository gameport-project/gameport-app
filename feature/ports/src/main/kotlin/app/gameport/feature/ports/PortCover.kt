package app.gameport.feature.ports

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.gameport.core.catalog.StoreItem
import app.gameport.core.catalog.sourcePlatforms
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.CoverPillState
import app.gameport.core.designsystem.component.CoverState
import app.gameport.core.designsystem.component.CoverStateMark
import app.gameport.core.designsystem.component.HighlightedCover
import app.gameport.core.designsystem.component.Track
import app.gameport.core.designsystem.component.highlight
import app.gameport.core.designsystem.theme.WarnAmber
import app.gameport.core.model.Art
import app.gameport.core.model.DisplaySettings
import app.gameport.core.model.SteamImages
import java.util.Locale

/** The cover of one game on Steam, with the header of the game where it has no portrait. */
internal fun steamCover(appId: Int): Art = Art(SteamImages.asset(appId, "library_600x900.jpg"), listOfNotNull(SteamImages.asset(appId, "header.jpg")))

/** The wide picture shown behind the page while this cover is highlighted: the game's own on Steam, else the cover of the port. */
internal fun backdropArt(item: StoreItem): Art? = item.game?.let { Art(SteamImages.asset(it.appId, "library_hero.jpg"), listOf(SteamImages.asset(it.appId, "header.jpg"))) }
    ?: item.entry.manifest.media.cover?.let { Art(it.url) }

/**
 * A port in the store, as a cover of the library: where its files come from at the upper left, how finished it is at the upper right, and at the foot whether it is here.
 * The pictures the catalog carries already have the name on them; the capsule of one game of a port with several gets it from the card.
 */
@Composable
internal fun PortCover(
    item: StoreItem,
    display: DisplaySettings,
    pill: CoverPillState,
    ready: Boolean,
    installed: Boolean,
    onHighlight: () -> Unit,
    onOpen: () -> Unit,
) {
    val manifest = item.entry.manifest
    val game = item.game
    val cover = manifest.media.cover
    val name = coverName(item, Locale.getDefault().language)
    val written = game == null && cover != null
    // A game of a port is playable with it or not; the port itself is installed or not.
    val here = if (game != null) ready else installed
    pill.Track(item.key)
    HighlightedCover(
        hover = display.hoverAnimation,
        showPill = display.heroBanner,
        pillSize = display.pillSize,
        keepHighlighted = pill.held && pill.activeId == item.key,
        onPositioned = { pill.positions[item.key] = it },
        onHighlightChanged = { active ->
            pill.highlight(item.key, active)
            if (active) onHighlight()
        },
    ) { frame, highlighted ->
        val titled = !written && display.coverTitles && !(display.heroBanner && highlighted)
        CoverCard(
            art = if (game != null) steamCover(game.appId) else Art(cover?.url.orEmpty()),
            name = if (titled) name else "",
            onClick = onOpen,
            frame = frame,
            // A card that does not draw its name says it to who cannot see its picture.
            modifier = if (titled) Modifier else Modifier.semantics { contentDescription = name },
            topStart = {
                // Where the files come from, in the color of the brand; a game of a port also says which port plays it.
                val platforms = if (game != null) listOf(game.platform) else manifest.sourcePlatforms
                platforms.forEach { CoverChip(platformName(it), accent = sourceColor(it), contentColor = sourceColor(it)) }
                if (game != null) CoverChip(stringResource(R.string.game_via, manifest.name))
            },
            topEnd = { if (manifest.status != RELEASED) CoverChip(stringResource(statusName(manifest.status)), accent = WarnAmber, contentColor = WarnAmber) },
            // At the left of the foot, as in the library: the middle is where a picture or the card writes the name.
            price = { Row(Modifier.fillMaxWidth()) { CoverStateMark(if (here) CoverState.Installed else CoverState.NotInstalled) } },
        )
    }
}

internal const val RELEASED = "released"

internal fun statusName(status: String): Int = when (status) {
    RELEASED -> R.string.port_status_released
    "beta" -> R.string.port_status_beta
    else -> R.string.port_status_experimental
}
