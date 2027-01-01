package app.gameport.feature.ports

import app.gameport.core.ports.forCard
import app.gameport.core.catalog.Compatibility
import app.gameport.core.catalog.announcedFamilies
import app.gameport.core.catalog.announcedHere
import app.gameport.core.catalog.hasFlatPorts
import app.gameport.core.catalog.presentCategories
import app.gameport.core.ports.PortFileSizes
import app.gameport.core.catalog.assetPatternFor
import android.content.Intent
import app.gameport.core.ports.bringNewer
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
import app.gameport.core.catalog.storeItems
import app.gameport.core.catalog.filtered
import app.gameport.core.catalog.entryOf
import app.gameport.core.catalog.forDevice
import app.gameport.core.device.DeviceProfile
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.PortInstaller
import app.gameport.core.ports.PortOwnership
import app.gameport.core.ports.PortUpdate
import app.gameport.core.ports.PortUpdates
import app.gameport.core.model.DisplaySettings
import app.gameport.core.settings.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The store: every port this device can show, what the filters keep of them, and what the filters can offer. */
data class PortsUi(
    val loading: Boolean = true,
    val shown: List<StoreItem> = emptyList(),
    val total: Int = 0,
    val filters: PortFilters = PortFilters(),
    /** The consoles of the whole store, the one with the most covers first: the tabs do not move with a search. */
    val consoles: List<String> = emptyList(),
    val hasEmulators: Boolean = false,
    /** The covers whose games the account has, by key of the item. */
    val owned: Set<String> = emptySet(),
    /** Whether the filters have these to offer: a choice nothing answers to is not shown. */
    val hasVerified: Boolean = false,
    val hasElsewhere: Boolean = false,
    val hasUpdates: Boolean = false,
    /** The families of headsets some port names. */
    val families: List<String> = emptyList(),
    val hasFlat: Boolean = false,
    /** The categories some port is in. */
    val categories: List<String> = emptyList(),
    val installed: Set<String> = emptySet(),
    /** The covers of the store that can be played now, by key of the item. */
    val ready: Set<String> = emptySet(),
    val leftOut: Int = 0,
    /** The ids of the games whose files are on this device, by port id. */
    val present: Map<String, Set<String>> = emptyMap(),
    /** How the player wants the covers: their size, spacing, names, pill and highlight, as in the library. */
    val display: DisplaySettings = DisplaySettings(),
    /** The installed ports with something newer to bring, by port id. */
    val updated: Set<String> = emptySet(),
    /** What the installer is doing with the ports, by port id. */
    val installs: Map<String, PortInstallState> = emptyMap(),
)

private class Loaded(val entries: List<PortEntry>, val leftOut: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PortsViewModel @Inject constructor(
    private val catalog: PortCatalog,
    private val device: DeviceProfile,
    private val installer: PortInstaller,
    private val ownership: PortOwnership,
    private val settings: UserSettings,
    private val portUpdates: PortUpdates,
) : ViewModel() {
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val filters = MutableStateFlow(PortFilters())

    init {
        viewModelScope.launch {
            catalog.observe().collect { load -> loaded.value = Loaded(load.forDevice(device.vrPlatform?.id, device.countedModel), load.skipped.size) }
        }
        // The list there is shows at once, and a newer one takes its place when there is one.
        viewModelScope.launch { catalog.refresh() }
    }

    private val installed: StateFlow<Set<String>> = loaded.filterNotNull()
        .flatMapLatest { installer.observeInstalled(it.entries.map { entry -> entry.manifest }) }.flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** What is on the device: the games of Steam of each port, and the ports whose files only the player can bring that are not known to have them. */
    private class OnDevice(val present: Map<String, Set<String>> = emptyMap(), val lacking: Set<String> = emptySet())

    // It changes when an install goes from one step to another, not all along a download. Files are looked for, which the page does not wait for.
    private val onDevice = combine(loaded.filterNotNull(), installed, installer.phases) { all, installed, _ ->
        val present = all.entries.associate { it.manifest.id to installer.gamesPresent(it.manifest) }
        OnDevice(present, all.entries.map { it.manifest }.filter { it.id in installed && installer.toProvide(it, present[it.id].orEmpty()).isNotEmpty() }.map { it.id }.toSet())
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Eagerly, OnDevice())

    // The games the account has, asked once the catalog is there: the filter of the games owned needs it.
    private val ownedApps = MutableStateFlow<Set<Int>>(emptySet())

    init {
        viewModelScope.launch {
            ownership.apps()?.let { ownedApps.value = it }
        }
    }

    private val updated = portUpdates.updates.map { newer -> newer.filterValues { it.any }.keys }.distinctUntilChanged()

    private val narrowed = combine(filters, updated, ::Pair)

    val ui: StateFlow<PortsUi> = combine(loaded, narrowed, installed, onDevice, ownedApps) { all, (filters, updated), installed, onDevice, owned ->
        if (all == null) return@combine PortsUi(filters = filters)
        val present = onDevice.present
        // Ready: the port is installed and has the games this cover needs.
        val isReady = { item: StoreItem -> item.entry.manifest.id in installed && item.entry.manifest.id !in onDevice.lacking && present[item.entry.manifest.id].orEmpty().containsAll(item.entry.manifest.neededSteam(item.game?.sourceId)) }
        // Owned: every game the cover needs is in the library of the account, or already on the device (a personal copy counts).
        val isOwned = { item: StoreItem ->
            val manifest = item.entry.manifest
            val needed = manifest.neededSteam(item.game?.sourceId)
            needed.isNotEmpty() && needed.all { id ->
                id in present[manifest.id].orEmpty() || manifest.data?.sources?.firstOrNull { it.id == id }?.appId?.let { it in owned } == true
            }
        }
        val shown = all.entries.storeItems(filters, updated, isReady)
        PortsUi(
            loading = false,
            shown = shown,
            total = all.entries.size,
            filters = filters,
            consoles = consolesOf(all.entries.storeItems(PortFilters())),
            hasEmulators = all.entries.any { it.manifest.isEmulator },
            owned = shown.filter(isOwned).map { it.key }.toSet(),
            hasVerified = all.entries.any { it.compatibility == Compatibility.VERIFIED },
            hasElsewhere = all.entries.any { !it.compatibility.announcedHere },
            hasUpdates = updated.isNotEmpty(),
            families = all.entries.announcedFamilies(),
            hasFlat = all.entries.hasFlatPorts(),
            categories = all.entries.presentCategories(),
            installed = installed,
            ready = shown.filter(isReady).map { it.key }.toSet(),
            leftOut = all.leftOut,
            present = present,
            updated = updated,
        )
    }.combine(installer.states.map { states -> states.mapValues { it.value.forCard() } }.distinctUntilChanged()) { ui, installs -> ui.copy(installs = installs) }.combine(settings.display) { ui, display -> ui.copy(display = display) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PortsUi(display = settings.display.value))

    fun onQuery(value: String) = filters.update { it.copy(query = value) }

    fun onFilters(value: PortFilters) = filters.update { value.copy(query = it.query) }

    fun launchIntent(item: StoreItem): Intent? = installer.launchIntent(item.entry.manifest, device.isHeadset)

    /** The one tap of the port's page: the games it needs for this cover, then the port. */
    fun onInstall(item: StoreItem) {
        val manifest = item.entry.manifest
        installer.install(manifest, device.vrPlatform?.id, manifest.neededSteam(item.game?.sourceId))
    }

    fun onCancel(item: StoreItem) = installer.cancel(item.entry.manifest.id)

    fun onUpdate(item: StoreItem) {
        val manifest = item.entry.manifest
        portUpdates.updates.value[manifest.id]?.let { installer.bringNewer(manifest, device.vrPlatform?.id, it) }
    }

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
    /** What only the player can bring (a ROM, a disc, a folder), and is not known to be there. */
    val toProvide: List<app.gameport.core.ports.PortNeed> = emptyList(),
    /** The games that were put in place without a file the port needs, by id of source. */
    val lacking: Map<String, app.gameport.core.ports.LackingFile> = emptyMap(),
    /** The version on this device is one its author calls a pre-release. */
    val preRelease: Boolean = false,
    /** The family and the model of this device, to point them out among the devices of the port. */
    val deviceFamily: String? = null,
    val deviceModel: String = "",
    /** What the app of the port weighs, when the catalog says so. */
    val appSize: Long? = null,
    /** The most the files of the games of this page take, when Steam says so. */
    val filesAtMost: Long? = null,
) {
    /** The port is installed with the games of Steam it needs: it can be opened, if only to choose a file in it. */
    val canOpen: Boolean get() = installed && present.containsAll(needed)

    /** It has everything it needs: it can be played. */
    val ready: Boolean get() = canOpen && toProvide.isEmpty()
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
    private val fileSizes: PortFileSizes,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<PortRoute>()
    private val id = route.id
    private val owned = MutableStateFlow<Map<Int, Boolean>>(emptyMap())
    private val entry = MutableStateFlow<PortEntry?>(null)
    private val loading = MutableStateFlow(true)
    private val looks = MutableStateFlow(0)
    private val appSize = MutableStateFlow<Long?>(null)
    private val filesAtMost = MutableStateFlow<Long?>(null)

    /** The page is in front again: files may have been put in place meanwhile, by the player or by the port. */
    fun onShown() = looks.update { it + 1 }

    init {
        viewModelScope.launch {
            entry.value = catalog.load().entryOf(id, device.vrPlatform?.id, device.countedModel)
            loading.value = false
            entry.value?.let { found ->
                val manifest = found.manifest
                launch { appSize.value = catalog.appSize(manifest.id, manifest.apk.assetPatternFor(device.vrPlatform?.id)) }
                val needed = neededOf(found)
                val games = manifest.data?.sources.orEmpty().filter { it.id in needed }
                launch { filesAtMost.value = fileSizes.atMost(games) }
            }
            // Whether the account has the games the port plays, so the page says it before anything is tried.
            entry.value?.manifest?.data?.sources.orEmpty().filter { it.type == "steam" }.forEach { source ->
                val appId = source.appId ?: return@forEach
                launch { ownership.owns(appId, source.branch ?: "public")?.let { answer -> owned.update { it + (appId to answer) } } }
            }
        }
    }

    /** What is on the device for [entry], as it was during the step [phase] of its install. */
    private class OnDevice(
        val entry: PortEntry?,
        val phase: app.gameport.core.ports.PortPhase?,
        val installed: Boolean = false,
        val present: Set<String> = emptySet(),
        val toProvide: List<app.gameport.core.ports.PortNeed> = emptyList(),
        val lacking: Map<String, app.gameport.core.ports.LackingFile> = emptyMap(),
        val preRelease: Boolean = false,
        val origins: Map<String, String> = emptyMap(),
        val version: String? = null,
    )

    // Looked at when the page shows and when the install goes from one step to another, not all along a download, and never by the thread that draws the page.
    private val onDevice = combine(
        entry,
        entry.flatMapLatest { installer.observeInstalled(listOfNotNull(it?.manifest)) },
        installer.phases.map { it[id] }.distinctUntilChanged(),
        looks,
    ) { entry, installed, phase, _ ->
        val manifest = entry?.manifest ?: return@combine OnDevice(null, phase)
        val present = installer.gamesPresent(manifest)
        val here = id in installed
        OnDevice(
            entry, phase, here, present, installer.toProvide(manifest, present), installer.lackingFiles(manifest), preRelease = here && installer.isPreRelease(id),
            origins = manifest.data?.sources.orEmpty().filter { it.type == "steam" }.mapNotNull { s -> installer.originOf(id, s.id)?.let { s.id to it } }.toMap(),
            version = if (here) installer.installedVersion(manifest) else null,
        )
    }.flowOn(Dispatchers.IO)

    /** The last step shown: it stays until what is on the device was looked at after it, for the page not to say in between what was true before it. */
    private var lastStep: PortInstallState? = null

    val ui: StateFlow<PortUi> = combine(
        entry,
        loading,
        onDevice,
        installer.states.map { it[id] }.distinctUntilChanged(),
        combine(portUpdates.updates, owned, installer.requested) { newer, owned, requested -> Triple(newer, owned, requested) },
    ) { entry, loading, device, state, (newer, owned, requested) ->
        // The install of a port is one at a time, but it is about one game: the page of another game of the port is not its page, and keeps
        // saying what it says (it can be played) while Portal downloads or fails.
        val about = entry?.manifest?.primaryGame(requested[id].orEmpty())?.sourceId
        val mine = route.game == null || about == null || about == route.game
        if (state != null) lastStep = state.takeIf { mine }
        PortUi(
            loading = loading || device.entry !== entry, entry = entry, installed = device.installed, install = if (state != null) state.takeIf { mine } else lastStep?.takeIf { device.phase != null },
            immersive = this.device.isHeadset, present = device.present, toProvide = device.toProvide, lacking = device.lacking, preRelease = device.preRelease,
            update = newer[id] ?: PortUpdate(), origins = device.origins,
            dropFolder = entry?.let { installer.dropFolder(it.manifest).path.removePrefix(android.os.Environment.getExternalStorageDirectory().path + "/") }.orEmpty(),
            version = device.version,
            focus = route.game, needed = entry?.let { neededOf(it) }.orEmpty(), owned = owned,
            deviceFamily = this.device.vrPlatform?.id, deviceModel = this.device.countedModel,
        )
    }.combine(appSize) { ui, size -> ui.copy(appSize = size) }.combine(filesAtMost) { ui, size -> ui.copy(filesAtMost = size) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PortUi())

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
        installer.bringNewer(entry.manifest, device.vrPlatform?.id, newer)
    }

    val gameLanguage: StateFlow<String> = settings.gameLanguage

    fun onGameLanguage(language: String) = settings.setGameLanguage(language)

    fun onCancel() = installer.cancel(id)

    /** Opens again the confirmation Android asked for the install under way. */
    fun onReopenConfirmation() {
        installer.reopenConfirmation()
    }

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
