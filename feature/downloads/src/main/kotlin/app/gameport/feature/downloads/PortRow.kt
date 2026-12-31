package app.gameport.feature.downloads

import app.gameport.core.designsystem.component.PillButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PortVersionText
import app.gameport.core.designsystem.component.WorkCard

/** A port that is installed, as a game is: its cover, its name and what can be done with it. One being installed is a [PortWorkRow]. */
@Composable
internal fun PortRow(port: PortDownload, onOpen: () -> Unit, onPlay: () -> Unit, onUninstall: () -> Unit) {
    WorkCard(
        cover = { PortCover(port) },
        info = {
            WorkTitle(portName(port), onOpen)
            // Installed, as a game is: said so, with the version, and the newer one when there is one.
            if (port.hasUpdate) UpdatePill() else Text(stringResource(R.string.downloads_installed))
            PortVersionText(port.version, port.availableVersion)
        },
        actions = {
            if (port.ready) PillButton(stringResource(R.string.downloads_play), Icons.Filled.PlayArrow, onPlay, kind = ButtonKind.PRIMARY)
            else if (port.canOpen) PillButton(stringResource(R.string.downloads_open), Icons.AutoMirrored.Filled.OpenInNew, onPlay)
            UninstallButton(onUninstall)
        },
    )
}
