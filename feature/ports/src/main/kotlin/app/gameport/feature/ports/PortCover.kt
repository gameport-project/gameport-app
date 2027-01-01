package app.gameport.feature.ports

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Warning
import app.gameport.core.catalog.PortManifest
import app.gameport.core.designsystem.component.StateChip
import app.gameport.core.designsystem.theme.InkMuted
import app.gameport.core.designsystem.theme.OkGreen
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.gameport.core.catalog.StoreItem
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.CoverPillState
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
 * A port in the store: a cover with a band under it saying where it stands.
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
            // A card that does not draw its name says it to who cannot see its picture.
            modifier = if (titled) Modifier else Modifier.semantics { contentDescription = name },
            // Only a game that is ready says its port up there: the foot says it otherwise.
            topStart = { if (game != null && here) CoverChip(stringResource(R.string.game_via, manifest.name)) },
            frame = frame,
            footer = { CardState(manifest, game = game != null, done = here) },
        )
    }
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
