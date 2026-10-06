package app.gameport

import androidx.navigation.NavController
import android.app.Activity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import app.gameport.core.model.AuthState
import app.gameport.feature.auth.AuthRoute
import app.gameport.feature.auth.authScreen
import app.gameport.feature.compat.CompatRoute
import app.gameport.feature.compat.compatScreen
import app.gameport.feature.store.StoreGameRoute
import app.gameport.feature.store.StoreRoute
import app.gameport.feature.store.storeGameScreen
import app.gameport.feature.store.storeScreen
import app.gameport.feature.downloads.DownloadsRoute
import app.gameport.feature.downloads.downloadsScreen
import app.gameport.feature.game.gameScreen
import app.gameport.feature.game.gameCompatScreen
import app.gameport.feature.game.gameControllersScreen
import app.gameport.feature.game.navigateToGameCompat
import app.gameport.feature.game.gameAchievementsScreen
import app.gameport.feature.game.navigateToGameAchievements
import app.gameport.feature.game.gameSavesScreen
import app.gameport.feature.game.gameSettingsScreen
import app.gameport.feature.game.navigateToGameControllers
import app.gameport.feature.game.navigateToGameSaves
import app.gameport.feature.game.navigateToGameSettings
import app.gameport.feature.game.navigateToGame
import app.gameport.feature.library.GuestHomeRoute
import app.gameport.feature.library.LibraryRoute
import app.gameport.feature.library.guestHomeScreen
import app.gameport.feature.settings.SettingsRoute
import app.gameport.feature.settings.settingsScreen
import app.gameport.feature.library.libraryScreen

@Composable
fun GamePortApp(viewModel: AppViewModel = hiltViewModel()) {
    // The height of the app's window is known to the dialogs, which keep to about 70 % of it.
    app.gameport.core.designsystem.ProvideAppWindowHeight { GamePortContent(viewModel) }
}

@Composable
private fun GamePortContent(viewModel: AppViewModel) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(keepScreenOn, window) {
        if (keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val navController = rememberNavController()
    val signedIn = authState is AuthState.SignedIn
    val withoutSteam by viewModel.useWithoutSteam.collectAsStateWithLifecycle()

    // Signing in is optional: without an account (and by the player's choice) GamePort opens on the ports, which need none.
    LaunchedEffect(signedIn, withoutSteam) {
        val target: Any = when {
            signedIn -> LibraryRoute
            withoutSteam -> GuestHomeRoute
            else -> AuthRoute
        }
        val here = navController.currentDestination
        val alreadyThere = when (target) {
            LibraryRoute -> here?.hasRoute<LibraryRoute>()
            GuestHomeRoute -> here?.hasRoute<GuestHomeRoute>()
            else -> here?.hasRoute<AuthRoute>()
        }
        if (alreadyThere == true) return@LaunchedEffect
        navController.navigate(target) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }

    NavHost(navController = navController, startDestination = AuthRoute) {
        authScreen()
        guestHomeScreen(onOpenSettings = { navController.navigate(SettingsRoute()) })
        libraryScreen(
            onGameClick = navController::navigateToGame,
            onOpenDownloads = { navController.navigate(DownloadsRoute) },
            onOpenSettings = { navController.navigate(SettingsRoute()) },
            onOpenSteamSettings = { navController.navigate(SettingsRoute(account = true)) },
            onOpenGameSettings = navController::navigateToGameSettings,
            onOpenCompat = { navController.navigate(CompatRoute) },
            onOpenStore = { navController.navigate(StoreRoute) },
            onOpenStoreGame = { navController.navigate(StoreGameRoute(it)) },
        )
        compatScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame, onUnownedClick = { navController.navigate(StoreGameRoute(it)) })
        storeScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame, onStoreGame = { navController.navigate(StoreGameRoute(it)) })
        storeGameScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame)
        settingsScreen(onBack = navController::goBack)
        downloadsScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame)
        gameScreen(onBack = navController::goBack, onOpenSettings = navController::navigateToGameSettings, onOpenSaves = navController::navigateToGameSaves, onOpenControllers = navController::navigateToGameControllers, onOpenCompat = navController::navigateToGameCompat, onOpenAchievements = navController::navigateToGameAchievements, onOpenSteamSettings = { navController.navigate(SettingsRoute(account = true)) })
        gameControllersScreen(onBack = navController::goBack)
        gameCompatScreen(onBack = navController::goBack)
        gameAchievementsScreen(onBack = navController::goBack)
        gameSavesScreen(onBack = navController::goBack)
        gameSettingsScreen(onBack = navController::goBack)
    }
    // What a new version changes, and the games to patch again when it needs it.
    if (signedIn) app.gameport.whatsnew.WhatsNewHost()
}

/**
 * Goes back one page, but never past the first one: a second tap on a back arrow, arriving while the page is
 * already closing, would otherwise pop the library too and leave an empty screen.
 */
private fun NavController.goBack() {
    if (previousBackStackEntry != null) popBackStack()
}
