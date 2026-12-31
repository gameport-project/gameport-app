package app.gameport.feature.game

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.gameport.core.install.GameInstallRepository
import app.gameport.core.model.ExtraContent
import app.gameport.core.settings.PlayHistoryStore
import app.gameport.core.steam.SteamLibraryRepository
import app.gameport.core.sync.AndroidCatalogRepository
import app.gameport.core.sync.CatalogTextsRepository
import app.gameport.core.sync.SaveStateRepository
import app.gameport.core.sync.StoreDlc
import app.gameport.core.sync.StoreDlcRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the page of a game shows besides the state of the game: when it was last played, what the store says of it, and its extra content. */
internal data class GamePageExtras(
    /** When the game was last started from GamePort, in milliseconds. */
    val lastPlayed: Long? = null,
    /** When the saves of this device and of Steam were last seen to agree, in milliseconds. */
    val savesSynced: Long? = null,
    val summary: String? = null,
    val tags: List<String> = emptyList(),
    val release: String? = null,
    val modes: List<String> = emptyList(),
    val content: ExtraContent = ExtraContent(),
    /** What Steam's shop sells and the account does not have. */
    val notOwned: List<StoreDlc> = emptyList(),
    /** The pictures the shop gives for the extra content, by number. */
    val contentPictures: Map<Int, String> = emptyMap(),
)

@HiltViewModel
internal class GamePageExtrasViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext context: Context,
    private val library: SteamLibraryRepository,
    private val installer: GameInstallRepository,
    history: PlayHistoryStore,
    saves: SaveStateRepository,
    catalog: AndroidCatalogRepository,
    texts: CatalogTextsRepository,
    dlcShop: StoreDlcRepository,
) : ViewModel() {
    private val appId = savedStateHandle.toRoute<GameRoute>().appId
    private val language = app.gameport.core.model.CatalogLanguages.of(Locale.getDefault())
    private val shop = MutableStateFlow<List<StoreDlc>>(emptyList())

    init {
        viewModelScope.launch { shop.value = dlcShop.of(appId, Locale.getDefault().country.ifEmpty { "US" }, language) }
    }

    private data class Words(val summary: String?, val tags: List<String>, val release: String?, val modes: List<String>)

    private val words = combine(catalog.observe(), texts.observe(language), texts.observe(ENGLISH)) { listed, mine, english ->
        val app = listed?.of(appId)
        Words(
            summary = mine?.summary(appId) ?: english?.summary(appId),
            tags = app?.tags.orEmpty().mapNotNull { mine?.tagName(it) ?: english?.tagName(it) },
            release = app?.release?.toString(),
            modes = app?.modes.orEmpty(),
        )
    }

    private val content = combine(library.observeGame(appId), installer.observeInstalledDlc(appId), installer.observeDlcWork(appId), library.observeLibrary(), shop) { game, (installed, removable), work, known, sold ->
        val dlc = game?.androidBuild?.dlc.orEmpty()
        val mine = dlc.filter { it.owned }.map { it.appId }.toSet() + known.ownedAppIds
        Triple(ExtraContent.of(dlc, installed, removable, work), sold.filter { it.appId !in mine }, sold.mapNotNull { item -> item.image?.let { item.appId to it } }.toMap())
    }

    private val times = combine(history.lastPlayed, saves.observe(appId)) { played, overview ->
        val synced = overview.cloudSeenMillis.takeIf { overview.files.isNotEmpty() && overview.inSync && it > 0 }
        played[appId] to synced
    }

    val extras: StateFlow<GamePageExtras> = combine(times, words, content) { (played, synced), words, (owned, notOwned, pictures) ->
        GamePageExtras(played, synced, words.summary, words.tags, words.release, words.modes, owned, notOwned, pictures)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GamePageExtras())

    fun onInstallDlc(dlcAppId: Int) {
        viewModelScope.launch { library.observeGame(appId).first()?.let { installer.installDlc(it, dlcAppId) } }
    }

    fun onRemoveDlc(dlcAppId: Int) {
        viewModelScope.launch { library.observeGame(appId).first()?.let { installer.removeDlc(it, dlcAppId) } }
    }

    fun onDismissDlcError() = installer.clearDlcError(appId)

    private companion object {
        const val ENGLISH = "en"
    }
}
