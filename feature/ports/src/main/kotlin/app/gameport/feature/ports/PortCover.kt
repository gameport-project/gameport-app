package app.gameport.feature.ports

import app.gameport.core.designsystem.component.CoverPanel
import app.gameport.core.designsystem.component.CoverAction
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.gameport.core.catalog.StoreItem
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.HighlightedCover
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
 * A port in the store: its cover alone, with one mark at the upper right saying where it stands.
 * The pictures the catalog carries already have the name on them; the capsule of one game of a port with several gets it from the card.
 */
@Composable
internal fun PortCover(
    item: StoreItem,
    display: DisplaySettings,
    installed: Boolean,
    onHighlight: () -> Unit,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
) {
    val manifest = item.entry.manifest
    val game = item.game
    val cover = manifest.media.cover
    val name = coverName(item, Locale.getDefault().language)
    val written = game == null && cover != null
    val panel: (@Composable () -> Unit)? = if (!display.heroBanner) null else ({
        val action = if (installed) CoverAction(stringResource(R.string.port_play), Icons.Filled.PlayArrow, onPlay)
        else CoverAction(stringResource(R.string.port_see), Icons.Outlined.Info, onOpen)
        CoverPanel(name, action, display.pillSize)
    })
    HighlightedCover(
        hover = display.hoverAnimation,
        panel = panel,
        onHighlightChanged = { active -> if (active) onHighlight() },
    ) { frame, highlighted ->
        val titled = !written && display.coverTitles && !(panel != null && highlighted)
        CoverCard(
            art = if (game != null) steamCover(game.appId) else Art(cover?.url.orEmpty()),
            name = if (titled) name else "",
            onClick = onOpen,
            // A card that does not draw its name says it to who cannot see its picture.
            modifier = if (titled) Modifier else Modifier.semantics { contentDescription = name },
            topEnd = { PortMark(manifest.status, installed) },
            frame = frame,
        )
    }
}

/** Installed, else how finished the port is when it is not yet. */
@Composable
private fun PortMark(status: String, installed: Boolean) {
    val (label, colour) = when {
        installed -> R.string.port_state_installed to InstalledInk
        status == BETA -> R.string.port_status_beta to BetaInk
        status != RELEASED -> R.string.port_status_experimental to ExperimentalInk
        else -> return
    }
    CoverChip(stringResource(label), accent = colour)
}

private const val BETA = "beta"
private val InstalledInk = Color(0xFF8DF0A0)
private val BetaInk = Color(0xFFFFC14D)
private val ExperimentalInk = Color(0xFF6CC0FF)

internal const val RELEASED = "released"

internal fun statusName(status: String): Int = when (status) {
    RELEASED -> R.string.port_status_released
    "beta" -> R.string.port_status_beta
    else -> R.string.port_status_experimental
}
