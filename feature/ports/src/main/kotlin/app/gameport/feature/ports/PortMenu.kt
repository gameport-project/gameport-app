package app.gameport.feature.ports

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WindowHeader
import app.gameport.core.designsystem.shell.HeaderActions
import app.gameport.core.designsystem.shell.HeaderPill
import app.gameport.core.designsystem.shell.ShellWindow
import app.gameport.core.designsystem.theme.Dimens

/** The menu of a port in the header: its GitHub page, the language of its games and the uninstall, each only where it means something. */
@Composable
internal fun PortHeaderMenu(ui: PortUi, entry: PortEntry, gameLanguage: String, actions: PortPageActions) {
    // Nothing to offer while an install runs or has failed.
    if (ui.install != null) return
    val repo = entry.manifest.links.repo
    val language = entry.manifest.data?.sources.orEmpty().any { it.type == "steam" }
    if (repo == null && !language && !ui.canOpen) return
    var open by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) UninstallDialog(ui, onDismiss = { asking = false }) { asking = false; actions.onUninstall() }
    HeaderActions {
        HeaderPill(Icons.Outlined.Menu, stringResource(R.string.port_menu), { open = true })
        ShellWindow(open, onDismiss = { open = false }) {
            WindowHeader(stringResource(R.string.port_menu), stringResource(R.string.port_menu_close), { open = false })
            val wide = Modifier.fillMaxWidth()
            if (repo != null) PillButton(stringResource(R.string.port_github_page), GithubIcon, { actions.onOpenRepository(repo) }, wide)
            if (language) LanguageButton(gameLanguage, actions.onGameLanguage, Dimens.Control, wide)
            if (ui.canOpen) PillButton(stringResource(R.string.port_uninstall), Icons.Filled.Delete, { open = false; asking = true }, wide, ButtonKind.DESTRUCTIVE)
        }
    }
}
