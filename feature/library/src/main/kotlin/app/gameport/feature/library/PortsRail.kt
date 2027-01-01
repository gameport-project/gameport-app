package app.gameport.feature.library

import app.gameport.core.designsystem.component.HighlightedCover
import app.gameport.core.designsystem.component.CoverPanel
import app.gameport.core.designsystem.component.CoverAction
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.fillMaxWidth
import app.gameport.core.designsystem.layout.coverWidthFor
import app.gameport.core.designsystem.component.COVER_CORNER
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.UpdateBadge
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.Art
import app.gameport.core.model.DisplaySettings

/** The ports installed from the store, as a row of covers. Hidden from the button on its title, and from the home settings. */
@Composable
internal fun PortsRail(ports: List<InstalledPort>, display: DisplaySettings, onOpen: (String, String?) -> Unit, onPlay: (String) -> Unit, onHide: () -> Unit) {
    val side = pageSide()
    Column {
        SectionHeader(stringResource(R.string.library_row_ports), Modifier.padding(horizontal = side).padding(bottom = 8.dp), icon = Icons.Filled.Extension, caps = false, trailing = {
            PillButton(stringResource(R.string.library_ports_hide), Icons.Filled.VisibilityOff, onClick = onHide, height = Dimens.ControlSmall)
        })
        LazyRow(
            contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(display.coverSpacing.dp.dp),
        ) {
            items(ports, key = { it.key }) { port ->
                val shape = RoundedCornerShape(COVER_CORNER)
                val panel: (@Composable () -> Unit)? = if (!display.heroBanner) null else ({
                    // Started from here when its games are on the device; its page says what is missing otherwise.
                    val action = if (port.ready) CoverAction(stringResource(R.string.library_play), Icons.Filled.PlayArrow) { onPlay(port.id) }
                    else CoverAction(stringResource(R.string.library_see), Icons.Outlined.Info) { onOpen(port.id, port.game) }
                    CoverPanel(port.name, action, display.pillSize)
                })
                HighlightedCover(display.hoverAnimation, Modifier.width(coverWidthFor(display.coverSize.dp)), panel) { frame, _ ->
                    Box(frame.fillMaxWidth().aspectRatio(2f / 3f).clip(shape).glass(shape).clickable { onOpen(port.id, port.game) }) {
                        port.coverUrl?.let { GameImage(art = Art(it, listOfNotNull(port.fallbackUrl)), contentDescription = port.name, modifier = Modifier.fillMaxSize()) }
                        // Everything here is installed: no installed or ready mark, only the update, as on the games.
                        if (port.hasUpdate) UpdateBadge(Modifier.align(Alignment.TopStart).padding(8.dp), size = 18.dp)
                    }
                }
            }
        }
    }
}
