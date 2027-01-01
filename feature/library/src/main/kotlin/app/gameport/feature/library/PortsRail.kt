package app.gameport.feature.library

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.CoverRail
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.card.PortCard
import app.gameport.core.designsystem.component.card.PortCardActions
import app.gameport.core.designsystem.component.card.PortCardModel
import app.gameport.core.designsystem.layout.coverWidthFor
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.Art
import app.gameport.core.model.DisplaySettings
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.PortStanding

/** What a port of the home can ask for. */
internal data class PortRailActions(
    val onOpen: (String, String?) -> Unit,
    val onPlay: (String) -> Unit,
    val onUpdate: (String) -> Unit,
    val onCancel: (String) -> Unit,
)

/** The ports installed from the store, as a row of covers. Hidden from the button on its title, and from the home settings. */
@Composable
internal fun PortsRail(
    ports: List<InstalledPort>,
    installs: Map<String, PortInstallState>,
    display: DisplaySettings,
    actions: PortRailActions,
    onHide: () -> Unit,
    details: ResumeViewModel = hiltViewModel(),
) {
    val side = pageSide()
    val width = coverWidthFor(display.coverSize.dp)
    val reports by details.portReports.collectAsStateWithLifecycle()
    CoverRail(
        display, ports, key = { it.key }, side = side, width = width,
        header = {
            SectionHeader(stringResource(R.string.library_row_ports), it.padding(horizontal = side), icon = Icons.Filled.Extension, caps = false, trailing = {
                PillButton(stringResource(R.string.library_ports_hide), Icons.Filled.VisibilityOff, onClick = onHide, height = Dimens.ControlSmall)
            })
        },
        cell = { port, fitted ->
            val standing = when {
                !port.ready -> PortStanding.FILES_MISSING
                port.hasUpdate -> PortStanding.UPDATE
                else -> PortStanding.READY
            }
            PortCard(
                model = PortCardModel(
                    Art(port.coverUrl.orEmpty(), listOfNotNull(port.fallbackUrl)), port.name, port.platform, standing, port.verified, reports[port.id], installs[port.id], details.deviceKind,
                ),
                actions = PortCardActions(
                    onOpen = { actions.onOpen(port.id, port.game) },
                    onPlay = { actions.onPlay(port.id) },
                    onInstall = { actions.onOpen(port.id, port.game) },
                    onUpdate = { actions.onUpdate(port.id) },
                    onCancel = { actions.onCancel(port.id) },
                ),
                hoverFace = display.heroBanner,
                onDwell = { details.loadPortReports(port.id) },
                modifier = Modifier.width(fitted),
            )
        },
    )
}
