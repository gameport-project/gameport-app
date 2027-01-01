package app.gameport

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.navigation.NavController
import android.app.Activity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.navigation.compose.currentBackStackEntryAsState
import app.gameport.core.designsystem.shell.LocalTourTargets
import app.gameport.core.designsystem.shell.TourOverlay
import app.gameport.core.designsystem.shell.TourTransition
import app.gameport.core.designsystem.shell.TourTargets
import app.gameport.core.model.TourKind
import app.gameport.feature.game.gameDemoScreens
import app.gameport.feature.game.navigateToGame
import app.gameport.feature.game.isTourDemo
import app.gameport.feature.game.navigateToTourDemo
import app.gameport.feature.downloads.downloadsDemoScreen
import app.gameport.feature.downloads.isDownloadsDemo
import app.gameport.feature.downloads.navigateToDownloadsDemo
import app.gameport.feature.store.isStoreGameDemo
import app.gameport.feature.store.navigateToStoreGameDemo
import app.gameport.feature.store.storeGameDemoScreen
import kotlinx.coroutines.delay
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import app.gameport.feature.game.gamePerformanceScreen
import app.gameport.feature.game.navigateToGamePerformance
import app.gameport.feature.game.gameControllersScreen
import app.gameport.feature.game.navigateToGameCompat
import app.gameport.feature.game.gameAchievementsScreen
import app.gameport.feature.game.gameWorkshopScreen
import app.gameport.feature.game.gameMockupScreen
import app.gameport.feature.game.navigateToSteamPage
import app.gameport.feature.game.steamPageScreen
import app.gameport.feature.game.navigateToGameWorkshop
import app.gameport.feature.game.navigateToGameAchievements
import app.gameport.feature.game.gameSavesScreen
import app.gameport.feature.game.gameSettingsScreen
import app.gameport.feature.game.navigateToGameControllers
import app.gameport.feature.game.navigateToGameSaves
import app.gameport.feature.game.navigateToGameSettings
import app.gameport.feature.game.navigateToGame
import app.gameport.feature.ports.GuestHomeRoute
import app.gameport.feature.ports.PortRoute
import app.gameport.feature.ports.PortsNewsViewModel
import app.gameport.feature.ports.PortsRoute
import app.gameport.feature.ports.guestHomeScreen
import app.gameport.feature.ports.portScreen
import app.gameport.feature.ports.portsScreen
import app.gameport.feature.library.HomeRoute
import app.gameport.feature.library.LibraryNav
import app.gameport.feature.library.LibraryRoute
import app.gameport.feature.settings.SettingsRoute
import app.gameport.feature.settings.settingsScreen
import app.gameport.feature.library.libraryScreens
import app.gameport.whatsnew.HomeMoment
import app.gameport.whatsnew.PortsNewsHost
import app.gameport.whatsnew.newsOver
import app.gameport.whatsnew.windowInUse

/** How long a page takes to replace another. */
private const val PAGE_FADE_MS = 90

@Composable
fun GamePortApp(viewModel: AppViewModel = hiltViewModel(), openWorkshop: Int? = null, onWorkshopOpened: () -> Unit = {}, openMockup: Boolean = false, onMockupOpened: () -> Unit = {}) {
    // The height of the app's window is known to the dialogs, which keep to about 70 % of it.
    app.gameport.core.designsystem.layout.ProvideAppWindowHeight { GamePortContent(viewModel, openWorkshop, onWorkshopOpened, openMockup, onMockupOpened) }
}

@Composable
private fun GamePortContent(viewModel: AppViewModel, openWorkshop: Int?, onWorkshopOpened: () -> Unit, openMockup: Boolean, onMockupOpened: () -> Unit) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(keepScreenOn, window) {
        if (keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val navController = rememberNavController()
    // The pages shown are kept among the last actions of GamePort's crash log. The pattern of the route only, never what is in it.
    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            app.gameport.core.sync.AppCrashLog.pageShown(destination.route?.substringBefore('/')?.substringBefore('?')?.substringAfterLast('.') ?: "?")
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    val signedIn = authState is AuthState.SignedIn
    val withoutSteam by viewModel.useWithoutSteam.collectAsStateWithLifecycle()

    val ports: PortsNewsViewModel = hiltViewModel()
    // Nothing of the ports is offered on a device the list has none for. Not known yet counts as some.
    val hasPorts = ports.hasPorts.collectAsStateWithLifecycle()
    val offerPorts = remember { { hasPorts.value != false } }
    val portsNewsOpen by ports.open.collectAsStateWithLifecycle()
    LaunchedEffect(signedIn) { if (signedIn) ports.prepare() else ports.onSignedOut() }

    // Signing in is optional: without an account (and by the player's choice) GamePort opens on the ports, which need none.
    val guest = withoutSteam && offerPorts()
    LaunchedEffect(signedIn, guest) {
        val target: Any = when {
            signedIn -> HomeRoute
            guest -> GuestHomeRoute
            else -> AuthRoute
        }
        val here = navController.currentDestination
        val alreadyThere = when (target) {
            HomeRoute -> here?.hasRoute<HomeRoute>()
            GuestHomeRoute -> here?.hasRoute<GuestHomeRoute>()
            else -> here?.hasRoute<AuthRoute>()
        }
        if (alreadyThere == true) return@LaunchedEffect
        navController.navigate(target) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }

    // The Workshop of a game asked for from outside opens once the account is signed in, on top of the home.
    LaunchedEffect(signedIn, openWorkshop) {
        if (!signedIn || openWorkshop == null) return@LaunchedEffect
        navController.navigateToGameWorkshop(openWorkshop)
        onWorkshopOpened()
    }

    // The page of a game with made-up data (the one of the tour), asked for by a debug build only (see MainActivity): it needs no account, so a phone or an emulator can show it.
    LaunchedEffect(openMockup) {
        if (!openMockup) return@LaunchedEffect
        // After the start-up navigation (sign-in or home), which would otherwise take the page back.
        kotlinx.coroutines.delay(800)
        navController.navigate(app.gameport.feature.game.GameDemoRoute)
        onMockupOpened()
    }

    if (signedIn) app.gameport.feature.settings.AgeAsk()
    val targets = remember { TourTargets() }
    CompositionLocalProvider(LocalTourTargets provides targets, app.gameport.core.designsystem.shell.LocalTourStarter provides { kind -> viewModel.tour.start(kind) }) {
    val shell = remember { app.gameport.core.designsystem.shell.ShellState() }
    val shown = navController.currentBackStackEntryAsState().value?.destination
    app.gameport.core.designsystem.shell.AppShell(
        visible = showsShell(signedIn, shown),
        state = shell,
        nav = shellNav(navController, shown, hasPorts.value != false),
        tools = { ShellTools(navController, shown) },
    ) {
    // A page opens at once: a short fade, not the 700 ms of the library's default, during which both pages are drawn.
    NavHost(
        navController = navController,
        startDestination = AuthRoute,
        enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        exitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
        popEnterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        popExitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
    ) {
        authScreen(offerPorts)
        guestHomeScreen(onOpenPort = { id, game -> navController.navigate(PortRoute(id, game)) }, onOpenSettings = { navController.navigate(SettingsRoute()) })
        portsScreen(onBack = navController::goBack, onOpenPort = { id, game -> navController.navigate(PortRoute(id, game)) })
        portScreen(onBack = navController::goBack)
        libraryScreens(
            LibraryNav(
                onGameClick = navController::navigateToGame,
                onOpenSettings = { navController.navigate(SettingsRoute()) },
                onOpenGameSettings = navController::navigateToGameSettings,
                onOpenStoreGame = { navController.navigate(StoreGameRoute(it)) },
                onOpenPort = { id, game -> navController.navigate(PortRoute(id, game)) },
                onOpenLibrary = { navController.openLibrary() },
                onSeeAllNew = { vr -> navController.navigate(StoreRoute(newOnly = true, kind = vr?.let { if (it) 1 else 0 } ?: -1)) },
            ),
            homeEntry = { navController.getBackStackEntry<HomeRoute>() },
        )
        compatScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame, onUnownedClick = { navController.navigate(StoreGameRoute(it)) })
        storeScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame, onStoreGame = { navController.navigate(StoreGameRoute(it)) })
        // A link to Steam opens in the browser GamePort has for its pages, so everything stays inside.
        storeGameScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame, onOpenSteam = navController::navigateToSteamPage)
        steamPageScreen(onBack = navController::goBack)
        settingsScreen(onBack = navController::goBack, onOpenGame = navController::navigateToGame)
        downloadsScreen(onBack = navController::goBack, onGameClick = navController::navigateToGame, onPortClick = { id, game -> navController.navigate(PortRoute(id, game)) })
        gameScreen(onBack = navController::goBack, onOpenSettings = navController::navigateToGameSettings, onOpenSaves = navController::navigateToGameSaves, onOpenControllers = navController::navigateToGameControllers, onOpenCompat = navController::navigateToGameCompat, onOpenPerformance = navController::navigateToGamePerformance, onOpenComfort = { navController.navigateToGameSettings(it, comfort = true) }, onOpenAchievements = navController::navigateToGameAchievements, onOpenSteamSettings = { navController.navigate(SettingsRoute(account = true)) }, onOpenWorkshop = navController::navigateToGameWorkshop, onOpenStore = { navController.navigate(StoreGameRoute(it)) }, onOpenSteamPage = navController::navigateToSteamPage)
        gameWorkshopScreen(onBack = navController::goBack)
        gameMockupScreen(onBack = navController::goBack)
        gameControllersScreen(onBack = navController::goBack)
        gameCompatScreen(onBack = navController::goBack)
        gamePerformanceScreen(onBack = navController::goBack)
        gameAchievementsScreen(onBack = navController::goBack)
        gameSavesScreen(onBack = navController::goBack)
        gameSettingsScreen(onBack = navController::goBack)
        // Pages of made-up values, for the guided tours.
        gameDemoScreens(onBack = navController::goBack)
        downloadsDemoScreen(onBack = navController::goBack)
        storeGameDemoScreen(onBack = navController::goBack)
    }
    }
    // What a new version changes, and the games to patch again when it needs it.
    // The windows of the chain can send the player to a page: the game being patched, or the page of the updates of GamePort.
    CompositionLocalProvider(
        app.gameport.whatsnew.LocalVerdictNavigation provides app.gameport.whatsnew.VerdictNavigation(
            openGame = { navController.navigateToGame(it) },
            openUpdates = { navController.navigate(SettingsRoute(updates = true)) },
        ),
    ) {
        // The window about the ports is alone on screen: what comes up meanwhile waits for it to be closed.
        if (signedIn && !portsNewsOpen) app.gameport.whatsnew.WhatsNewHost()
    }
    if (signedIn && !portsNewsOpen) app.gameport.whatsnew.ExpansionNoticeHost()
    if (signedIn) CompositionLocalProvider(app.gameport.core.designsystem.shell.LocalShellState provides shell) { TourHost(navController, viewModel) }
    val entry by navController.currentBackStackEntryAsState()
    val touring by viewModel.tour.active.collectAsStateWithLifecycle()
    val libraryReady by viewModel.libraryReady.collectAsStateWithLifecycle()
    PortsNewsHost(
        moment = HomeMoment(
            homeReady = signedIn && libraryReady && entry?.destination?.let { it.hasRoute<HomeRoute>() || it.hasRoute<LibraryRoute>() } == true,
            tour = touring != null || viewModel.tour.firstLaunchDue(),
            newsOver = signedIn && newsOver(),
            installing = keepScreenOn,
            focused = windowInUse(),
        ),
        ports = ports,
        onOpenPorts = { navController.navigate(PortsRoute) },
    )
    // Last, so it is in front: GamePort closed unexpectedly the time before. With or without a Steam account.
    AppCrashWindow()
    }
}

/**
 * Goes back one page, but never past the first one: a second tap on a back arrow, arriving while the page is
 * already closing, would otherwise pop the home too and leave an empty screen.
 */
private fun NavController.goBack() {
    if (previousBackStackEntry != null) popBackStack()
}

/**
 * The guided tours. The complete one opens by itself the first time and goes through every page; each page's own can be started from Settings > Help or
 * from the help button of the page. The page of a tour is opened first when it is not on screen, and the pages of a game (which a first launch has none
 * of) are pages of made-up values, so the tours show every button and notice. When a tour on such a page ends, the page is left.
 */
@Composable
private fun TourHost(navController: NavController, viewModel: AppViewModel) {
    val tour = viewModel.tour
    val active by tour.active.collectAsStateWithLifecycle()
    val entry by navController.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onHome = destination?.hasRoute<HomeRoute>() == true

    // The first time, the home shows itself a moment, then the complete tour starts.
    LaunchedEffect(onHome) {
        if (onHome && tour.firstLaunchDue()) {
            delay(1_200)
            if (tour.firstLaunchDue()) tour.startComplete()
        }
    }
    val kind = active
    // The tour of the home goes on to the library: its second part runs there.
    // Asked for on the library page, it is that second part alone, and the library is where it leaves the player.
    val fromLibrary = remember(kind) { kind == TourKind.HOME && !tour.chaining && destination?.hasRoute<LibraryRoute>() == true }
    var inLibrary by remember(kind) { androidx.compose.runtime.mutableStateOf(fromLibrary) }
    val secondPart = kind == TourKind.HOME && inLibrary
    val onPage = kind != null && destination?.let { if (secondPart) it.hasRoute<LibraryRoute>() else isPageOf(kind, it) } == true
    // A tour brings its page first. In the complete tour each page replaces the last, so the pages do not pile up.
    LaunchedEffect(kind, onPage, secondPart) {
        if (kind == null || onPage) return@LaunchedEffect
        if (tour.chaining && kind != TourKind.HOME) navController.popBackStack<HomeRoute>(inclusive = false)
        when (kind) {
            TourKind.HOME -> if (secondPart) navController.openLibrary() else navController.popBackStack<HomeRoute>(inclusive = false)
            TourKind.STORE -> navController.navigate(StoreRoute())
            TourKind.STORE_GAME -> navController.navigateToStoreGameDemo()
            TourKind.COMPAT_TABLE -> navController.navigate(CompatRoute)
            TourKind.DOWNLOADS -> navController.navigateToDownloadsDemo()
            TourKind.SETTINGS -> navController.navigate(SettingsRoute())
            TourKind.GAME, TourKind.GAME_COMPAT, TourKind.GAME_CONTROLLERS, TourKind.GAME_SAVES -> navController.navigateToTourDemo(kind)
        }
    }
    // In the complete tour, each page is entered with its mark growing in the middle of the screen, while the page opens behind it.
    var introduced by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<TourKind?>(null) }
    LaunchedEffect(kind) { if (kind == null) introduced = null }
    if (kind != null && tour.chaining && introduced != kind) {
        TourTransition(
            caption = stringResource(if (kind == TourKind.HOME) R.string.tour_caption_start else R.string.tour_caption_next),
            title = stringResource(tourPageName(kind)),
            icon = { TourPageIcon(kind) },
        ) { introduced = kind }
    } else if (kind != null && onPage) {
        val next = tour.upcoming
        val firstPart = kind == TourKind.HOME && !inLibrary
        val following = when {
            firstPart -> R.string.tour_home_all_title
            else -> next?.let { tourPageName(it) }
        }
        androidx.compose.runtime.key(kind, secondPart) {
            TourOverlay(if (secondPart) libraryTourSteps else tourSteps(kind), lastStepLabel = following?.let { stringResource(R.string.tour_next_page, stringResource(it)) }) { completed ->
                if (completed && firstPart) {
                    inLibrary = true
                } else {
                    val wasComplete = tour.chaining
                    tour.finish(completed)
                    // The tour is over: a page of made-up values is left, back to where the tour was started from, and the complete tour ends on the home.
                    if (tour.active.value == null) {
                        if (kind == TourKind.HOME && !fromLibrary) navController.popBackStack<HomeRoute>(inclusive = false)
                        else if (kind.onDemoPage || wasComplete) navController.goBack()
                    }
                }
            }
        }
    }
}

/** Whether [destination] is the page a tour of [kind] runs on: the real page, or the page of made-up values for a game's pages. */
private fun isPageOf(kind: TourKind, destination: androidx.navigation.NavDestination): Boolean = when (kind) {
    TourKind.HOME -> destination.hasRoute<HomeRoute>()
    TourKind.STORE -> destination.hasRoute<StoreRoute>()
    TourKind.COMPAT_TABLE -> destination.hasRoute<CompatRoute>()
    TourKind.SETTINGS -> destination.hasRoute<SettingsRoute>()
    TourKind.STORE_GAME -> destination.isStoreGameDemo()
    TourKind.DOWNLOADS -> destination.isDownloadsDemo()
    TourKind.GAME, TourKind.GAME_COMPAT, TourKind.GAME_CONTROLLERS, TourKind.GAME_SAVES -> destination.isTourDemo(kind)
}
