package app.gameport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.install.GameInstallRepository
import app.gameport.core.install.InstalledGames
import app.gameport.core.model.AuthState
import app.gameport.core.settings.TourController
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.SteamLibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AppViewModel @Inject constructor(
    private val authRepository: SteamAuthRepository,
    private val installer: GameInstallRepository,
    private val installedGames: InstalledGames,
    library: SteamLibraryRepository,
    settings: UserSettings,
    val tour: TourController,
) : ViewModel() {
    val authState: StateFlow<AuthState> = authRepository.authState

    /** The player chose to use GamePort without a Steam account. */
    val useWithoutSteam: StateFlow<Boolean> = settings.useWithoutSteam

    /** While installs run the screen must stay on, or the headset locks and pauses them. */
    val keepScreenOn: StateFlow<Boolean> = installer.isBusy

    /** The home has something to show: the games, or an account without any that was read to its end. */
    val libraryReady: StateFlow<Boolean> = library.observeLibrary().map { it.games.isNotEmpty() || !it.isScanning }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        // A player who used GamePort before the tours keeps the screens as they are: the tours are in Settings > Help.
        tour.decideFirstRun(alreadyUsed = settings.whatsNewSeen.value > 0 || installedGames.all().isNotEmpty())
        viewModelScope.launch { authRepository.restoreSession() }
    }
}
