package app.gameport.feature.ports

import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.gameport.core.catalog.PortCatalog
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.PortFilters
import app.gameport.core.catalog.PortGame
import app.gameport.core.catalog.SourceSelections
import app.gameport.core.catalog.StoreItem
import app.gameport.core.catalog.neededSteam
import app.gameport.core.catalog.primaryGame
import app.gameport.core.catalog.availableFamilies
import app.gameport.core.catalog.storeItems
import app.gameport.core.catalog.availableCategories
import app.gameport.core.catalog.availablePlatforms
import app.gameport.core.catalog.filtered
import app.gameport.core.catalog.forDevice
import app.gameport.core.device.DeviceProfile
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.PortInstaller
import app.gameport.core.ports.PortOwnership
import app.gameport.core.ports.PortUpdate
import app.gameport.core.ports.PortUpdates
import app.gameport.core.settings.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The store: every port this device can show, what the filters keep of them, and what the filters can offer. */
data class PortsUi(
    val loading: Boolean = true,
    val shown: List<StoreItem> = emptyList(),
    val total: Int = 0,
    val filters: PortFilters = PortFilters(),
    val platforms: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val families: List<String> = emptyList(),
    val installed: Set<String> = emptySet(),
    /** The covers of the store that can be played now, by key of the item. */
    val ready: Set<String> = emptySet(),
    val leftOut: Int = 0,
    /** The ids of the games whose files are on this device, by port id. */
    val present: Map<String, Set<String>> = emptyMap(),
)

private class Loaded(val entries: List<PortEntry>, val leftOut: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PortsViewModel @Inject constructor(
    private val catalog: PortCatalog,
    private val device: DeviceProfile,
    private val installer: PortInstaller,
    private val ownership: PortOwnership,
) : ViewModel() {
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val filters = MutableStateFlow(PortFilters())

    init {
        viewModelScope.launch {
            val load = catalog.load()
            loaded.value = Loaded(load.forDevice(device.vrPlatform?.id, device.countedModel), load.skipped.size)
        }
    }

    private val installed: StateFlow<Set<String>> = loaded.filterNotNull()
        .flatMapLatest { installer.observeInstalled(it.entries.map { entry -> entry.manifest }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    // What is on the device changes when a game finishes downloading: looked at again each time an install changes.
    private val present = combine(loaded.filterNotNull(), installer.states) { all, _ ->
        all.entries.associate { it.manifest.id to installer.gamesPresent(it.manifest) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // The games the account has, asked once the catalog is there: the filter of the games owned needs it.
    private val ownedApps = MutableStateFlow<Set<Int>>(emptySet())

    init {
        viewModelScope.launch {
            ownership.apps()?.let { ownedApps.value = it }
        }
    }

    val ui: StateFlow<PortsUi> = combine(loaded, filters, installed, present, ownedApps) { all, filters, installed, present, owned ->
        if (all == null) return@combine PortsUi(filters = filters)
        // Ready: the port is installed and has the games this cover needs.
        val isReady = { item: StoreItem -> item.entry.manifest.id in installed && present[item.entry.manifest.id].orEmpty().containsAll(item.entry.manifest.neededSteam(item.game?.sourceId)) }
        // Owned: every game the cover needs is in the library of the account, or already on the device (a personal copy counts).
        val isOwned = { item: StoreItem ->
            val manifest = item.entry.manifest
            val needed = manifest.neededSteam(item.game?.sourceId)
            needed.isNotEmpty() && needed.all { id ->
                id in present[manifest.id].orEmpty() || manifest.data?.sources?.firstOrNull { it.id == id }?.appId?.let { it in owned } == true
            }
        }
        val shown = all.entries.storeItems(filters, installed, isReady, isOwned)
        PortsUi(
            loading = false,
            shown = shown,
            total = all.entries.size,
            filters = filters,
            platforms = all.entries.availablePlatforms(),
            categories = all.entries.availableCategories(),
            families = all.entries.availableFamilies(),
            installed = installed,
            ready = shown.filter(isReady).map { it.key }.toSet(),
            leftOut = all.leftOut,
            present = present,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PortsUi())

    fun onQuery(value: String) = filters.update { it.copy(query = value) }

    fun onFilters(value: PortFilters) = filters.update { value.copy(query = it.query) }

    fun onTogglePlatform(id: String) = filters.update { it.copy(platforms = it.platforms.toggled(id)) }

    private fun Set<String>.toggled(id: String) = if (id in this) this - id else this + id

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** One port's page: the port, whether it is installed, and where its installation stands. */
data class PortUi(
    val loading: Boolean = true,
    val entry: PortEntry? = null,
    val installed: Boolean = false,
    val install: PortInstallState? = null,
    val immersive: Boolean = true,
    /** The sources of Steam whose files are not yet where the port reads them, once the port is installed. */
    val missingData: List<String> = emptyList(),
    /** The ids of the games of the port whose files are on this device. */
    val present: Set<String> = emptySet(),
    /** What is newer for this port: its app, and the games whose files Steam has a newer build of. */
    val update: PortUpdate = PortUpdate(),
    /** The game this page is about, when the port plays several and the player came from one of them. */
    val focus: String? = null,
    /** The version of the port installed on this device, when it is. */
    val version: String? = null,
    /** The games (ids of sources) the port needs on this page: the focus game and what it requires, else the required ones and the only one. */
    val needed: Set<String> = emptySet(),
    /** Whether the Steam account has each game, by Steam app id; absent while it is not known. */
    val owned: Map<Int, Boolean> = emptyMap(),
    /** Where the files of each game came from, `steam` or `manual`, by id of source: only for those on the device. */
    val origins: Map<String, String> = emptyMap(),
    /** The folder where the files of a game of the player's own can be put for GamePort to find them. */
    val dropFolder: String = "",
) {
    /** The port is installed and has every game it needs: it can be played. */
    val ready: Boolean get() = installed && present.containsAll(needed)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PortViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalog: PortCatalog,
    private val device: DeviceProfile,
    private val installer: PortInstaller,
    private val settings: UserSettings,
    private val portUpdates: PortUpdates,
    private val ownership: PortOwnership,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<PortRoute>()
    private val id = route.id
    private val owned = MutableStateFlow<Map<Int, Boolean>>(emptyMap())
    private val entry = MutableStateFlow<PortEntry?>(null)
    private val loading = MutableStateFlow(true)

    init {
        viewModelScope.launch {
            entry.value = catalog.load().forDevice(device.vrPlatform?.id, device.countedModel).firstOrNull { it.manifest.id == id }
            loading.value = false
            // Whether the account has the games the port plays, so the page says it before anything is tried.
            entry.value?.manifest?.data?.sources.orEmpty().filter { it.type == "steam" }.forEach { source ->
                val appId = source.appId ?: return@forEach
                launch { ownership.owns(appId, source.branch ?: "public")?.let { answer -> owned.update { it + (appId to answer) } } }
            }
        }
    }

    val ui: StateFlow<PortUi> = combine(
        entry,
        loading,
        entry.filterNotNull().flatMapLatest { installer.observeInstalled(listOf(it.manifest)) },
        installer.states,
        combine(portUpdates.updates, owned, installer.requested) { newer, owned, requested -> Triple(newer, owned, requested) },
    ) { entry, loading, installed, states, (newer, owned, requested) ->
        // The install of a port is one at a time, but it is about one game: the page of another game of the port is not its page, and keeps
        // saying what it says (it can be played) while Portal downloads or fails.
        val about = entry?.manifest?.primaryGame(requested[id].orEmpty())?.sourceId
        val mine = route.game == null || about == null || about == route.game
        PortUi(
            loading = loading, entry = entry, installed = id in installed, install = states[id]?.takeIf { mine }, immersive = device.isHeadset,
            present = entry?.let { installer.gamesPresent(it.manifest) }.orEmpty(),
            update = newer[id] ?: PortUpdate(),
            origins = entry?.manifest?.data?.sources.orEmpty().filter { it.type == "steam" }.mapNotNull { s -> installer.originOf(id, s.id)?.let { s.id to it } }.toMap(),
            dropFolder = entry?.let { installer.dropFolder(it.manifest).path.removePrefix(android.os.Environment.getExternalStorageDirectory().path + "/") }.orEmpty(),
            version = entry?.takeIf { id in installed }?.let { installer.installedVersion(it.manifest) },
            focus = route.game, needed = entry?.let { neededOf(it) }.orEmpty(), owned = owned,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PortUi())

    /** The games this page needs: the one it is about and what it requires, else the required ones, and the only game of a port with one. */
    private fun neededOf(entry: PortEntry): Set<String> = entry.manifest.neededSteam(route.game)

    /**
     * Does everything the port needs to work, on one tap: the games it cannot start without come first (downloaded, then put where the port
     * reads them), then the port itself if it is not installed. What is already there is not downloaded again.
     */
    fun onInstall() {
        val entry = entry.value ?: return
        installer.install(entry.manifest, device.vrPlatform?.id, neededOf(entry))
    }

    /** The player chose the folder of a game of their own: it is looked for there, checked, and copied where the port reads it, the original left as it is. */
    fun onImportFolder(sourceId: String, tree: android.net.Uri?) {
        val entry = entry.value ?: return
        if (tree == null) return installer.importFolder(entry.manifest, sourceId, null)
        val document = android.provider.DocumentsContract.getTreeDocumentId(tree).split(":", limit = 2)
        val root = if (document[0] == "primary") android.os.Environment.getExternalStorageDirectory() else java.io.File("/storage/" + document[0])
        installer.importFolder(entry.manifest, sourceId, java.io.File(root, document.getOrElse(1) { "" }))
    }

    /** The same for one more game of a port that plays several. */
    fun onGetGame(sourceId: String) {
        val entry = entry.value ?: return
        val data = entry.manifest.data ?: return
        installer.install(entry.manifest, device.vrPlatform?.id, SourceSelections.resolve(data, setOf(sourceId)).taken)
    }

    /** Brings what is newer: the app of the port, and the files of the games Steam has a newer build of. */
    fun onUpdate() {
        val entry = entry.value ?: return
        val newer = portUpdates.updates.value[id] ?: return
        installer.install(entry.manifest, device.vrPlatform?.id, newer.games, filesOnly = !newer.app, refresh = true)
    }

    val gameLanguage: StateFlow<String> = settings.gameLanguage

    fun onGameLanguage(language: String) = settings.setGameLanguage(language)

    fun onCancel() = installer.cancel(id)

    fun onRetry() = installer.retry(id)

    fun onDismissError() = installer.dismiss(id)

    fun onUninstall() {
        val entry = entry.value ?: return
        viewModelScope.launch { installer.uninstall(entry.manifest) }
    }

    /** The files come from Steam and no account is signed in: back to the sign-in. */
    fun onSignIn() = settings.setUseWithoutSteam(false)

    fun launchIntent(): Intent? = entry.value?.let { installer.launchIntent(it.manifest, device.isHeadset) }
}

@HiltViewModel
class GuestHomeViewModel @Inject constructor(private val settings: UserSettings) : ViewModel() {
    /** Back to the sign-in: the player wants to use a Steam account after all. */
    fun onSignIn() = settings.setUseWithoutSteam(false)
}
