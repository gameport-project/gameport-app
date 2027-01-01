package app.gameport.core.designsystem.component.card

import androidx.compose.runtime.Immutable
import app.gameport.core.catalog.SourcePlatform
import app.gameport.core.ports.canCancel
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
@Immutable
data class PortCardModel(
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
    /** The cover picture already carries the name: it is then not written over it at rest. */
    val nameOnArt: Boolean = false,
)

/** What a port card can ask for. */
data class PortCardActions(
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
    modifier: Modifier = Modifier,
    onHighlightChanged: (Boolean) -> Unit = {},
    /** The card stayed highlighted long enough for the reports of its players to be asked for. */
    onDwell: () -> Unit = {},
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
        installing -> listOfNotNull(CardAction(stringResource(R.string.card_cancel), Icons.Filled.Close, onClick = actions.onCancel).takeIf { state?.canCancel == true })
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
        hasButtons = buttons.isNotEmpty(),
        onHighlightChanged = onHighlightChanged,
        onDwell = onDwell,
    ) { frame ->
        val scale = frame.scale
        val deeper by animateFloatAsState(if (frame.open) 1f else 0f, tween(220), label = "port shade")
        Box(Modifier.fillMaxSize().background(CardShades.portRest))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = deeper }.background(CardShades.portOpen))
        val corner = 8.dp * scale
        level?.let { VerdictMark(it, Modifier.align(Alignment.TopStart).padding(corner), size = 26.dp * scale) }
        model.platform?.let { CardTag(platformCode(it), Modifier.align(Alignment.TopEnd).padding(corner), height = 26.dp * scale, scale = scale) }
        CardFoot(frame, model.name, showName && !model.nameOnArt, { portLines(model, installing, fraction) }, buttons, panel = false)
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

/** The id the card gives a computer game, whichever store it comes from. */
private const val ANY_PC = "pc"

/** The short names of the tag, where the maker's own is too long for it. */
private val SHORT_NAMES = mapOf("n64" to "N64", "ps1" to "PS1", "3ds" to "3DS", "gba" to "GBA", "xbox360" to "X360", "dreamcast" to "DC")

@Composable
private fun platformWords(id: String): String = platformName(if (id == ANY_PC) SourcePlatform.PC_OTHER else id)

@Composable
private fun platformCode(id: String): String = SHORT_NAMES[id] ?: platformWords(id)
