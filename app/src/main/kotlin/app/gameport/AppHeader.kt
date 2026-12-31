package app.gameport

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import app.gameport.core.designsystem.component.CountBadge
import app.gameport.core.designsystem.component.DiscordRoundButton
import app.gameport.core.designsystem.component.GlassIconButton
import app.gameport.core.designsystem.icon.CompatToolsIcon
import app.gameport.core.designsystem.shell.ShellNavItem
import app.gameport.core.designsystem.shell.ShellPageActions
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.shellDownloads
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.feature.auth.AuthRoute
import app.gameport.feature.compat.CompatRoute
import app.gameport.feature.downloads.DownloadsRoute
import app.gameport.feature.game.GameRoute
import app.gameport.feature.game.SteamPageRoute
import app.gameport.feature.library.HomeRoute
import app.gameport.feature.library.LibraryRoute
import app.gameport.feature.ports.GuestHomeRoute
import app.gameport.feature.ports.PortRoute
import app.gameport.feature.ports.PortsRoute
import app.gameport.feature.settings.SettingsRoute
import app.gameport.feature.store.StoreGameRoute
import app.gameport.feature.store.StoreRoute
import app.gameport.core.designsystem.R as DesignR
import app.gameport.feature.library.R as LibraryR

/** The header goes with the pages of an account: not the sign-in, not the guest's home (which has its own), not Steam's site, which takes the whole window. */
internal fun showsShell(signedIn: Boolean, destination: NavDestination?): Boolean =
    signedIn && destination != null && !destination.hasRoute<AuthRoute>() && !destination.hasRoute<GuestHomeRoute>() && !destination.hasRoute<SteamPageRoute>()

/** The sections of the app. */
@Composable
internal fun shellNav(navController: NavController, destination: NavDestination?, offerPorts: Boolean): List<ShellNavItem> {
    val store = destination?.hasRoute<StoreRoute>() == true || destination?.hasRoute<StoreGameRoute>() == true
    val ports = destination?.hasRoute<PortsRoute>() == true || destination?.hasRoute<PortRoute>() == true
    val tool = destination?.hasRoute<DownloadsRoute>() == true || destination?.hasRoute<CompatRoute>() == true || destination?.hasRoute<SettingsRoute>() == true
    // The page of a game lights the section it was opened from.
    val library = !store && !ports && !tool && runCatching { navController.getBackStackEntry<LibraryRoute>() }.isSuccess
    return listOfNotNull(
        ShellNavItem(stringResource(DesignR.string.nav_home), Icons.Filled.Home, selected = !store && !ports && !tool && !library, onClick = { navController.popBackStack<HomeRoute>(inclusive = false) }),
        ShellNavItem(stringResource(LibraryR.string.library_title), Icons.Filled.GridView, selected = library, onClick = { navController.openLibrary() }),
        ShellNavItem(
            stringResource(DesignR.string.nav_store), Icons.Filled.Storefront, selected = store,
            onClick = { navController.openSection(StoreRoute) }, modifier = Modifier.tourTarget(TourIds.HOME_STORE),
        ),
        // Only where there is a port to show: a device without VR has none as long as they all need it.
        if (offerPorts) ShellNavItem(stringResource(DesignR.string.nav_ports), Icons.Filled.Extension, selected = ports, onClick = { navController.openSection(PortsRoute) }) else null,
    )
}

internal fun NavController.openLibrary() = openSection(LibraryRoute)

/** Goes to a section: nothing when it is on screen, back to it when it is below, so it is found as it was left, else it opens over the home. */
private inline fun <reified T : Any> NavController.openSection(route: T) {
    if (currentDestination?.hasRoute<T>() == true || popBackStack<T>(inclusive = false)) return
    navigate(route) {
        popUpTo<HomeRoute>()
        launchSingleTop = true
    }
}

/** Goes to a tool of the header: nothing when it is on screen, back to it when it is below, else it opens. */
private inline fun <reified T : Any> NavController.openTool(destination: NavDestination?, route: T) {
    if (destination?.hasRoute<T>() != true && !popBackStack<T>(inclusive = false)) navigate(route)
}

/** The buttons at the right of the header: the downloads, the compatibility table, what the page adds (its bell), the settings and Discord. */
@Composable
internal fun RowScope.ShellTools(navController: NavController, destination: NavDestination?) {
    val compact = LocalConfiguration.current.screenWidthDp < Dimens.CompactWidth.value
    val size = if (compact) Dimens.HeaderButtonCompact else Dimens.HeaderButton
    Box(Modifier.tourTarget(TourIds.HOME_DOWNLOADS)) {
        GlassIconButton(onClick = { navController.openTool<DownloadsRoute>(destination, DownloadsRoute) }, modifier = Modifier.size(size)) {
            Icon(Icons.Filled.Download, contentDescription = stringResource(LibraryR.string.library_downloads), modifier = Modifier.size(20.dp))
        }
        // How many games are being installed sits on the button.
        CountBadge(shellDownloads(), Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp))
    }
    GlassIconButton(onClick = { navController.openTool<CompatRoute>(destination, CompatRoute) }, modifier = Modifier.size(size).tourTarget(TourIds.HOME_COMPAT)) {
        CompatToolsIcon(size = 28.dp, contentDescription = stringResource(LibraryR.string.library_compat))
    }
    ShellPageActions()
    // The page of a game has the gear of its own settings: two gears side by side could not be told apart.
    if (destination?.hasRoute<GameRoute>() != true) {
        GlassIconButton(onClick = { navController.openTool<SettingsRoute>(destination, SettingsRoute()) }, modifier = Modifier.size(size).tourTarget(TourIds.HOME_SETTINGS)) {
            Icon(Icons.Filled.Settings, contentDescription = stringResource(LibraryR.string.library_settings), tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
    DiscordRoundButton(size = size)
}
