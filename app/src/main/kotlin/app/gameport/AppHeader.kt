package app.gameport

import app.gameport.core.designsystem.theme.Dimens
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import app.gameport.core.designsystem.shell.ShellPageHelp
import app.gameport.feature.game.gameNoteCount
import app.gameport.feature.game.backToGame
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import app.gameport.core.designsystem.shell.HeaderButton
import app.gameport.core.designsystem.shell.headerButtonSize
import app.gameport.feature.library.AlertBell
import app.gameport.feature.settings.LookWindow
import app.gameport.feature.settings.R as SettingsR
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import app.gameport.core.designsystem.component.DiscordRoundButton
import app.gameport.core.designsystem.shell.ShellNavItem
import app.gameport.core.designsystem.shell.ShellPageActions
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.shellDownloads
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.feature.auth.AuthRoute
import app.gameport.feature.compat.CompatRoute
import app.gameport.feature.downloads.DownloadsRoute
import app.gameport.feature.game.GameAchievementsRoute
import app.gameport.feature.game.GameCompatRoute
import app.gameport.feature.game.GameControllersRoute
import app.gameport.feature.game.GamePerformanceRoute
import app.gameport.feature.game.GameMainTools
import app.gameport.feature.game.GameRoute
import app.gameport.feature.game.GameSavesRoute
import app.gameport.feature.game.GameSettingsRoute
import app.gameport.feature.game.GameWorkshopRoute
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
        ShellNavItem(stringResource(DesignR.string.nav_home), Icons.Outlined.Home, selected = !store && !ports && !tool && !library, onClick = { navController.popBackStack<HomeRoute>(inclusive = false) }),
        ShellNavItem(stringResource(LibraryR.string.library_title), Icons.Outlined.GridView, selected = library, onClick = { navController.openLibrary() }),
        ShellNavItem(
            stringResource(DesignR.string.nav_store), Icons.Outlined.Storefront, selected = store,
            onClick = { navController.openSection(StoreRoute()) }, modifier = Modifier.tourTarget(TourIds.HOME_STORE),
        ),
        // Only where there is a port to show: a device without VR has none as long as they all need it.
        if (offerPorts) ShellNavItem(stringResource(DesignR.string.nav_ports), Icons.Outlined.Power, selected = ports, onClick = { navController.openSection(PortsRoute) }) else null,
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

/** A page under the page of a game: its settings, its saves, its controls and the like. */
private fun NavDestination?.isUnderAGame(): Boolean = this != null && (
    hasRoute<GameSettingsRoute>() || hasRoute<GameSavesRoute>() || hasRoute<GameControllersRoute>() || hasRoute<GameAchievementsRoute>() ||
        hasRoute<GameCompatRoute>() || hasRoute<GamePerformanceRoute>() || hasRoute<GameWorkshopRoute>()
    )

/** The tools of the game on the pages under it, as on its page: its messages, its menu and its settings. The messages and the menu are on the page of the game. */
@Composable
private fun UnderGameTools(navController: NavController, destination: NavDestination?) {
    val appId = navController.currentBackStackEntry?.arguments?.getInt("appId") ?: return
    val settings = destination?.hasRoute<GameSettingsRoute>() == true
    GameMainTools(
        noteCount = navController.gameNoteCount(),
        onNotes = { navController.backToGame(appId, openMenu = false) },
        onMenu = { navController.backToGame(appId, openMenu = true) },
        onSettings = { if (!settings) navController.navigate(GameSettingsRoute(appId)) },
        settingsOpen = settings,
    )
}

/** The page of a game or of a port, or a page under it. */
private fun NavDestination?.isInsideAGame(): Boolean = this != null && (
    hasRoute<GameRoute>() || hasRoute<GameSettingsRoute>() || hasRoute<GameSavesRoute>() || hasRoute<GameControllersRoute>() || hasRoute<GameAchievementsRoute>() ||
        hasRoute<GameCompatRoute>() || hasRoute<GamePerformanceRoute>() || hasRoute<GameWorkshopRoute>() || hasRoute<PortRoute>() || hasRoute<StoreGameRoute>()
    )

/**
 * The buttons at the right of the header, in this order: the downloads, the compatibility table, the bell, what the page adds (its menu), the settings, the quick
 * personalisation and Discord. Once inside a game or a port (its page and every page under it), the general tools leave: only the ones of the page stay, with the
 * personalisation and Discord.
 */
@Composable
internal fun RowScope.ShellTools(navController: NavController, destination: NavDestination?) {
    val inGame = destination.isInsideAGame()
    var personalising by rememberSaveable { mutableStateOf(false) }
    if (!inGame) {
        val downloads = destination?.hasRoute<DownloadsRoute>() == true
        HeaderButton(
            Icons.Outlined.FileDownload, stringResource(LibraryR.string.library_downloads), { navController.openTool<DownloadsRoute>(destination, DownloadsRoute) },
            Modifier.tourTarget(TourIds.HOME_DOWNLOADS), selected = downloads,
            // How many games are being installed sits on the button.
            count = shellDownloads(),
        )
        HeaderButton(
            Icons.Outlined.Build, stringResource(LibraryR.string.library_compat), { navController.openTool<CompatRoute>(destination, CompatRoute) },
            Modifier.tourTarget(TourIds.HOME_COMPAT), selected = destination?.hasRoute<CompatRoute>() == true,
        )
        AlertBell(
            onOpenGame = { navController.navigate(StoreGameRoute(it)) },
            onOpenStorage = { navController.navigate(SettingsRoute()) },
            onOpenDownloads = { navController.openTool<DownloadsRoute>(destination, DownloadsRoute) },
            onOpenUpdates = { navController.navigate(SettingsRoute(updates = true)) },
            onOpenSteamSettings = { navController.navigate(SettingsRoute(account = true)) },
        )
    }
    ShellPageActions()
    if (destination.isUnderAGame()) UnderGameTools(navController, destination)
    if (!inGame) {
        HeaderButton(
            Icons.Outlined.Settings, stringResource(LibraryR.string.library_settings), { navController.openTool<SettingsRoute>(destination, SettingsRoute()) },
            Modifier.tourTarget(TourIds.HOME_SETTINGS), selected = destination?.hasRoute<SettingsRoute>() == true,
        )
    }
    // Apart from the tools of the page: what goes with the app, at the same place everywhere.
    Spacer(Modifier.width(if (LocalConfiguration.current.screenWidthDp < Dimens.HeaderWide.value) 8.dp else 16.dp))
    HeaderButton(Icons.Outlined.Palette, stringResource(SettingsR.string.look_title), { personalising = true }, selected = personalising)
    LookWindow(
        open = personalising,
        onClose = { personalising = false },
        onAllSettings = { personalising = false; navController.navigate(SettingsRoute(appearance = true)) },
    )
    DiscordRoundButton(size = headerButtonSize())
    // Last of all, so it is found at the same place on every page.
    ShellPageHelp(headerButtonSize())
}
