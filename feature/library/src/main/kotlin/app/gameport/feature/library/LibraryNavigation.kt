package app.gameport.feature.library

import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** The start page: what to resume, what is new, the favourites. */
@Serializable
data object HomeRoute

/** The full collection, with its search, filters and order. Reached from the home, which stays under it. */
@Serializable
data object LibraryRoute

/** Where the home and the library can send the player. */
class LibraryNav(
    val onGameClick: (Int) -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenGameSettings: (Int) -> Unit,
    val onOpenStoreGame: (Int) -> Unit,
    val onOpenPort: (String, String?) -> Unit,
    val onOpenLibrary: () -> Unit,
    /** The store on the new Android versions: VR ones, flat ones, or both where there are no tabs (null). */
    val onSeeAllNew: (vr: Boolean?) -> Unit,
)

/** Both pages share one state: the ViewModels live on the entry of the home ([homeEntry]), so the tab, the search and the filters stay. */
fun NavGraphBuilder.libraryScreens(nav: LibraryNav, homeEntry: () -> NavBackStackEntry) {
    composable<HomeRoute> { entry -> HomePage(nav, hiltViewModel(entry), hiltViewModel(entry)) }
    composable<LibraryRoute> { entry ->
        val home = remember(entry) { homeEntry() }
        LibraryPage(nav, hiltViewModel(home), hiltViewModel(home))
    }
}
