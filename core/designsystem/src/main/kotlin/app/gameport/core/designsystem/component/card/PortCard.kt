package app.gameport.core.designsystem.component.card

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.model.Art
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.PortReports
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.PortStanding

/** What the players of this kind of device say of a port, from their answers; null when there are none. */
fun PortReports.level(): CompatLevel? = when {
    works == 0 && fails == 0 -> null
    fails == 0 -> CompatLevel.WORKS
    works == 0 -> CompatLevel.FAILS
    else -> CompatLevel.MIXED
}

/** Everything a port card shows. [reports] is what was read of the players so far, [install] what the installer is doing with it. */
class PortCardModel(
    val art: Art,
    val name: String,
    /** The console or computer the files come from, "pc" for any computer. */
    val platform: String?,
    val standing: PortStanding,
    /** The catalog lists it as tried on this device. */
    val verified: Boolean,
    val reports: PortReports?,
    val install: PortInstallState?,
    val deviceKind: String,
)

/** What a port card can ask for. */
class PortCardActions(
    val onOpen: () -> Unit,
    val onPlay: () -> Unit,
    val onInstall: () -> Unit,
    val onUpdate: () -> Unit,
    val onCancel: () -> Unit,
)

/** A port as its cover, the same in the ports and on the home. */
@Composable
fun PortCard(
    model: PortCardModel,
    actions: PortCardActions,
    showName: Boolean,
    hoverFace: Boolean,
    onHighlightChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = model.install
    val installing = state != null && state !is PortInstallState.Failed
    val fraction = when (state) {
        is PortInstallState.Downloading -> state.progress
        is PortInstallState.FetchingData -> state.progress
        is PortInstallState.CopyingData -> state.progress
        is PortInstallState.Installing -> state.progress.takeIf { it > 0f }
        else -> null
    }
    val level = model.reports?.level() ?: CompatLevel.WORKS.takeIf { model.verified }
    val play = stringResource(R.string.cover_play)
    val buttons = when {
        installing -> listOf(CardAction(stringResource(R.string.card_cancel), Icons.Filled.Close, onClick = actions.onCancel))
        model.standing == PortStanding.READY -> listOf(CardAction(play, Icons.Filled.PlayArrow, onClick = actions.onPlay))
        model.standing == PortStanding.UPDATE -> listOf(
            CardAction(play, Icons.Filled.PlayArrow, onClick = actions.onPlay),
            CardAction(stringResource(R.string.card_update), Icons.Rounded.Download, CardButtonKind.UPDATE, actions.onUpdate),
        )
        model.standing == PortStanding.FILES_MISSING -> listOf(CardAction(stringResource(R.string.card_add_files), Icons.Filled.Folder, onClick = actions.onOpen))
        else -> listOf(CardAction(stringResource(R.string.card_install), Icons.Filled.Download, onClick = actions.onInstall))
    }
    GameCardFrame(
        art = model.art,
        description = model.name,
        onClick = actions.onOpen,
        modifier = modifier,
        hoverFace = hoverFace,
        hasButtons = true,
        onHighlightChanged = onHighlightChanged,
    ) { frame ->
        val scale = frame.scale
        val deeper by animateFloatAsState(if (frame.open) 1f else 0f, tween(220), label = "port shade")
        Box(Modifier.fillMaxSize().background(CardShades.portRest))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = deeper }.background(CardShades.portOpen))
        val corner = 8.dp * scale
        level?.let { VerdictMark(it, Modifier.align(Alignment.TopStart).padding(corner), size = 26.dp * scale) }
        model.platform?.let { CardTag(platformCode(it), Modifier.align(Alignment.TopEnd).padding(corner), height = 26.dp * scale, scale = scale) }
        CardFoot(frame, model.name, showName, portLines(model, installing, fraction), buttons, panel = false)
        if (installing) CardProgress(fraction, Modifier.align(Alignment.BottomCenter))
    }
}

/** Where the port stands, what players say of it, and what it is a game of. */
@Composable
private fun portLines(model: PortCardModel, installing: Boolean, fraction: Float?): List<CardLine> {
    val ready = CardLine(stringResource(R.string.card_port_ready), LineIcon.Vector(Icons.Filled.Check), CardColors.Ready)
    val standing = if (installing) {
        val words = fraction?.let { stringResource(R.string.card_installing_percent, (it * 100).toInt()) } ?: stringResource(R.string.card_installing)
        listOf(CardLine(words, LineIcon.Spinner, CardColors.Ready))
    } else {
        when (model.standing) {
            PortStanding.READY -> listOf(ready)
            PortStanding.UPDATE -> listOf(CardLine(stringResource(R.string.card_update_ready), LineIcon.Vector(Icons.Rounded.Download), CardColors.Ready), ready)
            PortStanding.FILES_MISSING -> listOf(CardLine(stringResource(R.string.card_port_files_missing), LineIcon.Vector(Icons.Filled.Folder), CardColors.Patch))
            PortStanding.NEEDS_STEAM -> listOf(CardLine(stringResource(R.string.card_port_needs_steam), LineIcon.Vector(Icons.Filled.LocalOffer), CardColors.Info))
            PortStanding.NEEDS_FILES -> listOf(CardLine(stringResource(R.string.card_port_needs_files), LineIcon.Vector(Icons.Filled.Folder), CardColors.Info))
            PortStanding.NOTHING_TO_PROVIDE -> listOf(CardLine(stringResource(R.string.card_port_nothing), LineIcon.Vector(Icons.Filled.Check), CardColors.Ready))
        }
    }
    val kind = model.platform?.let { CardLine(stringResource(R.string.card_port_game, platformWords(it)), LineIcon.Vector(Icons.Filled.DesktopWindows), CardColors.Neutral) }
    return standing + verdictLine(model.reports?.level() ?: CompatLevel.WORKS.takeIf { model.verified }, model.deviceKind) + listOfNotNull(kind)
}

/** Maker names, the same in every language: the short one of the tag and the long one of the line. */
private val PLATFORM_NAMES = mapOf(
    "pc" to ("PC" to "PC"), "n64" to ("N64" to "Nintendo 64"), "gamecube" to ("GameCube" to "GameCube"), "wii" to ("Wii" to "Wii"), "switch" to ("Switch" to "Switch"),
    "ps1" to ("PS1" to "PlayStation"), "ps2" to ("PS2" to "PlayStation 2"), "ps3" to ("PS3" to "PlayStation 3"), "ps4" to ("PS4" to "PlayStation 4"), "ps5" to ("PS5" to "PlayStation 5"),
    "psp" to ("PSP" to "PSP"), "3ds" to ("3DS" to "Nintendo 3DS"), "gba" to ("GBA" to "Game Boy Advance"), "xbox" to ("Xbox" to "Xbox"), "xbox360" to ("X360" to "Xbox 360"),
    "dreamcast" to ("DC" to "Dreamcast"), "arcade" to ("Arcade" to "Arcade"),
)

private fun platformCode(id: String): String = PLATFORM_NAMES[id]?.first ?: id.uppercase()

private fun platformWords(id: String): String = PLATFORM_NAMES[id]?.second ?: id.replace('-', ' ').uppercase()
