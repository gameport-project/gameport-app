package app.gameport.feature.game

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

@Serializable
data class GameRoute(val appId: Int)

/** What ties the header of the pages under a game to its own page. */
data class GameHeaderLink(
    /** A page under the game asked for the menu of the game. */
    val menuRequested: Boolean = false,
    val onMenuOpened: () -> Unit = {},
    val onNoteCount: (Int) -> Unit = {},
)

private const val MENU_REQUESTED = "menuRequested"
private const val NOTE_COUNT = "noteCount"

/** How many messages the page of the game under the one on screen has, zero when it is not there. */
@Composable
fun NavController.gameNoteCount(): Int {
    val game = runCatching { getBackStackEntry<GameRoute>() }.getOrNull() ?: return 0
    return game.savedStateHandle.getStateFlow(NOTE_COUNT, 0).collectAsStateWithLifecycle().value
}

/** Goes back to the page of the game, or opens it when the page on screen was reached without it; [openMenu] opens its menu there. */
fun NavController.backToGame(appId: Int, openMenu: Boolean) {
    if (!popBackStack<GameRoute>(inclusive = false)) navigate(GameRoute(appId))
    if (openMenu) currentBackStackEntry?.savedStateHandle?.set(MENU_REQUESTED, true)
}

@Serializable
data class GameSettingsRoute(val appId: Int, val comfort: Boolean = false)

@Serializable
data class GameSavesRoute(val appId: Int)

@Serializable
data class GameControllersRoute(val appId: Int)

@Serializable
data class GameAchievementsRoute(val appId: Int)

@Serializable
data class GameCompatRoute(val appId: Int)

@Serializable
data class GamePerformanceRoute(val appId: Int)

@Serializable
data class GameWorkshopRoute(val appId: Int)

fun NavController.navigateToGame(appId: Int) = navigate(GameRoute(appId))

fun NavController.navigateToGameSettings(appId: Int, comfort: Boolean = false) = navigate(GameSettingsRoute(appId, comfort))

fun NavController.navigateToGameSaves(appId: Int) = navigate(GameSavesRoute(appId))

fun NavController.navigateToGameControllers(appId: Int) = navigate(GameControllersRoute(appId))

fun NavController.navigateToGameAchievements(appId: Int) = navigate(GameAchievementsRoute(appId))

fun NavController.navigateToGameCompat(appId: Int) = navigate(GameCompatRoute(appId))

fun NavController.navigateToGamePerformance(appId: Int) = navigate(GamePerformanceRoute(appId))

fun NavController.navigateToGameWorkshop(appId: Int) = navigate(GameWorkshopRoute(appId))

/** A mock-up of a game's page with fixed data, to try a layout (see [GameMockupScreen]). */
@Serializable
data object GameMockupRoute

fun NavGraphBuilder.gameMockupScreen(onBack: () -> Unit) {
    composable<GameMockupRoute> { GameMockupScreen(onBack = onBack) }
}

fun NavGraphBuilder.gameScreen(onBack: () -> Unit, onOpenSettings: (Int) -> Unit, onOpenSaves: (Int) -> Unit, onOpenControllers: (Int) -> Unit, onOpenCompat: (Int) -> Unit, onOpenPerformance: (Int) -> Unit, onOpenComfort: (Int) -> Unit, onOpenAchievements: (Int) -> Unit, onOpenSteamSettings: () -> Unit, onOpenWorkshop: (Int) -> Unit, onOpenStore: (Int) -> Unit, onOpenSteamPage: (String, String) -> Unit) {
    composable<GameRoute> { entry ->
        val appId = entry.toRoute<GameRoute>().appId
        val menuRequested by entry.savedStateHandle.getStateFlow(MENU_REQUESTED, false).collectAsStateWithLifecycle()
        val header = GameHeaderLink(menuRequested, onMenuOpened = { entry.savedStateHandle[MENU_REQUESTED] = false }, onNoteCount = { entry.savedStateHandle[NOTE_COUNT] = it })
        GameScreen(header = header, onBack = onBack, onOpenSteamPage = onOpenSteamPage, onOpenSettings = { onOpenSettings(appId) }, onOpenSaves = { onOpenSaves(appId) }, onOpenControllers = { onOpenControllers(appId) }, onOpenCompat = { onOpenCompat(appId) }, onOpenPerformance = { onOpenPerformance(appId) }, onOpenComfort = { onOpenComfort(appId) }, onOpenAchievements = { onOpenAchievements(appId) }, onOpenSteamSettings = onOpenSteamSettings, onOpenWorkshop = { onOpenWorkshop(appId) }, onOpenStore = { onOpenStore(appId) })
    }
}

fun NavGraphBuilder.gameWorkshopScreen(onBack: () -> Unit) {
    composable<GameWorkshopRoute> { WorkshopScreen(onBack = onBack) }
}

fun NavController.navigateToSteamPage(url: String, title: String) = navigate(SteamPageRoute(url, title))

fun NavGraphBuilder.steamPageScreen(onBack: () -> Unit) {
    composable<SteamPageRoute> { SteamPageScreen(onBack = onBack) }
}

fun NavGraphBuilder.gameSettingsScreen(onBack: () -> Unit) {
    composable<GameSettingsRoute> { GameSettingsScreen(onBack = onBack) }
}

fun NavGraphBuilder.gameSavesScreen(onBack: () -> Unit) {
    composable<GameSavesRoute> { SavesScreen(onBack = onBack) }
}

fun NavGraphBuilder.gameControllersScreen(onBack: () -> Unit) {
    composable<GameControllersRoute> { ControllersScreen(onBack = onBack) }
}

fun NavGraphBuilder.gameCompatScreen(onBack: () -> Unit) {
    composable<GameCompatRoute> { GameCompatScreen(onBack = onBack) }
}

fun NavGraphBuilder.gamePerformanceScreen(onBack: () -> Unit) {
    composable<GamePerformanceRoute> { GamePerformanceScreen(onBack = onBack) }
}

fun NavGraphBuilder.gameAchievementsScreen(onBack: () -> Unit) {
    composable<GameAchievementsRoute> { AchievementsScreen(onBack = onBack) }
}
