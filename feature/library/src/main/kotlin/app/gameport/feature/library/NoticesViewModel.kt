package app.gameport.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.model.PatchAllInfo
import app.gameport.core.model.SteamConnection
import app.gameport.core.steam.SteamLibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the bell tells besides the games: how GamePort stands with Steam, and what can be updated or patched. */
data class NoticesUi(
    /** Names of the installed games Steam has a newer build for. */
    val updates: List<String> = emptyList(),
    /** The version of GamePort itself that can be installed, when a newer one exists. */
    val appUpdate: String? = null,
    val connection: SteamConnection = SteamConnection.ONLINE,
    /** How many installed games are behind on patches, and the run that patches them. */
    val patchAll: PatchAllInfo = PatchAllInfo(0, null),
    /** The names of the games, for the window of the patch run. */
    val names: Map<Int, String> = emptyMap(),
) {
    val patchAllVisible: Boolean get() = patchAll.behind > 0 || patchAll.running

    val hasNotices: Boolean get() = appUpdate != null || updates.isNotEmpty() || connection != SteamConnection.ONLINE || patchAllVisible

    /** What the badge of the bell counts. A connection being made, or one the player turned off, is nothing to act on. */
    val count: Int get() = listOf(appUpdate != null, updates.isNotEmpty(), patchAllVisible, connection == SteamConnection.UNREACHABLE).count { it }
}

@HiltViewModel
class NoticesViewModel @Inject constructor(
    private val source: UpdatesSource,
    library: SteamLibraryRepository,
) : ViewModel() {
    val ui: StateFlow<NoticesUi> = combine(
        source.observe(), source.observeApp(), source.observeConnection(), source.observePatchAll(),
        library.observeLibrary().map { it.games.associate { game -> game.appId to game.name } },
    ) { updates, app, connection, patchAll, names -> NoticesUi(updates, app, connection, patchAll, names) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NoticesUi())

    fun onPatchAll() = source.patchAll()

    fun onStopPatchAll() = source.stopPatchAll()

    fun onClosePatchAll() = source.clearPatchAll()
}
