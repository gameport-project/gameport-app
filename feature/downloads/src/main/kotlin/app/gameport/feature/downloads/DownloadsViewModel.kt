package app.gameport.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.catalog.PortCatalog
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.primaryGame
import app.gameport.core.ports.PortInstallState
import app.gameport.core.ports.PortInstaller
import app.gameport.core.install.GameInstallRepository
import app.gameport.core.install.GameUpdatesRepository
import app.gameport.core.model.Game
import app.gameport.core.model.InstallState
import app.gameport.core.model.SpeedUnit
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.SteamLibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One line of the page: a game and where its install stands. [game] is null if the library lacks it. */
data class DownloadEntry(val appId: Int, val game: Game?, val state: InstallState, val installedAt: Long? = null)

/** Work in progress first, then the games with an update, then what needs attention, then what is installed; the latest installed or updated first in each. */
internal fun downloadsOrder(withUpdate: Set<Int>): Comparator<DownloadEntry> = compareBy<DownloadEntry> {
    when (it.state) {
        is InstallState.Downloading, InstallState.Patching, is InstallState.Installing, InstallState.Finishing, InstallState.Queued, is InstallState.ChoosingVersion, is InstallState.ChoosingDuplicate -> 0
        is InstallState.Installed -> if (it.appId in withUpdate) 1 else 3
        is InstallState.Interrupted, is InstallState.Failed -> 2
        else -> 3
    }
}.thenByDescending { it.installedAt ?: 0L }.thenBy { it.game?.name?.lowercase() ?: "~" }

/** A port being installed, or whose install stopped, with the page of the port to open. */
data class PortDownload(
    val manifest: PortManifest,
    /** Where the install stands; null for a port that is installed and not being worked on, which stays in the list as an installed game does. */
    val state: PortInstallState?,
    val game: app.gameport.core.catalog.PortGame? = null,
    val ready: Boolean = false,
    val hasUpdate: Boolean = false,
    /** It can be opened, if only to choose in it a file that only the player can bring. */
    val canOpen: Boolean = false,
    /** The parts of the install under way, or that failed. */
    val plan: app.gameport.core.ports.PortPlan? = null,
    /** The version of the installed app, and the newer one when there is an update of the app. Null when not known. */
    val version: String? = null,
    val availableVersion: String? = null,
) {
    val key: String get() = "port:" + manifest.id + "/" + game?.sourceId.orEmpty()
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    library: SteamLibraryRepository,
    private val installer: GameInstallRepository,
    private val updatesRepository: GameUpdatesRepository,
    settings: UserSettings,
    private val portInstaller: PortInstaller,
    private val catalog: PortCatalog,
    private val portLibrary: app.gameport.core.ports.PortLibrary,
    private val device: app.gameport.core.device.DeviceProfile,
    private val adult: app.gameport.core.settings.AdultApps,
    private val footprints: app.gameport.core.install.GameFootprints,
) : ViewModel() {
    val speedUnit: StateFlow<SpeedUnit> = settings.speedUnit

    /** Installed games Steam has a newer build for. */
    val updatable: StateFlow<Set<Int>> = updatesRepository.updates
        .map { list -> list.map { it.appId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val entries: StateFlow<List<DownloadEntry>> = combine(library.observeLibrary(), installer.observeAll(), updatable, adult.hidden) { lib, states, withUpdate, leftOut ->
        // A game with no licence any more is still named and pictured while it is installed.
        val games = (lib.gone + lib.games).associateBy { it.appId }
        // An adult game the player may not see is not listed, not even by its number while its name is looked for.
        states.filterKeys { it !in leftOut }.map { (appId, state) -> DownloadEntry(appId, games[appId], state, installer.installedAt(appId)) }.sortedWith(downloadsOrder(withUpdate))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Measured again when a game comes or goes: reading the folders takes a moment. */
    val storage: StateFlow<Storage?> = installer.observeAll()
        .map { states -> states.filterValues { it is InstallState.Installed }.keys }
        .distinctUntilChanged()
        .map { Storage(footprints.ofInstalled().mapValues { it.value.knownBytes }, footprints.freeBytes()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val portManifests = catalog.observe().map { load -> load.all.associateBy { it.id } }

    /**
     * The ports on this page, as the games are: first the ones being installed or that failed, then the ones installed, which stay. An installed
     * port that plays several games is listed by its games, each on its own.
     */
    val ports: StateFlow<List<PortDownload>> = combine(portManifests, portInstaller.states, portInstaller.requested, portLibrary.observe(), portInstaller.plans) { manifests, states, requested, installed, plans ->
        val working = states.mapNotNull { (id, state) -> manifests[id]?.let { PortDownload(it, state, it.primaryGame(requested[id].orEmpty()), plan = plans[id]) } }.sortedBy { it.manifest.name }
        val resting = installed.filter { it.manifest.id !in states }.map { PortDownload(it.manifest, null, it.game, it.ready, it.hasUpdate, it.canOpen, version = it.version, availableVersion = it.availableVersion) }
        working + resting
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun launchIntent(port: PortDownload) = portInstaller.launchIntent(port.manifest, device.isHeadset)

    fun onUninstallPort(port: PortDownload) {
        viewModelScope.launch { portInstaller.uninstall(port.manifest) }
    }

    fun onCancelPort(id: String) = portInstaller.cancel(id)

    fun onDismissPort(id: String) = portInstaller.dismiss(id)

    fun onRetryPort(id: String) = portInstaller.retry(id)

    fun onReopenPortConfirmation() {
        portInstaller.reopenConfirmation()
    }

    init {
        // The page that lists updates asks Steam again when it opens.
        viewModelScope.launch { runCatching { updatesRepository.check() } }
    }

    fun onUpdate(entry: DownloadEntry) {
        entry.game?.let(installer::update)
    }

    fun onCancel(appId: Int) = installer.cancel(appId)

    fun onPause(appId: Int) = installer.pause(appId)

    /** Opens again the confirmation Android asked for the install under way. */
    fun onReopenConfirmation(entry: DownloadEntry) = installer.askConfirmationAgain(entry.appId, entry.game)

    fun onDiscard(appId: Int) = installer.discard(appId)

    fun onUninstall(appId: Int) = installer.uninstall(appId)

    fun onResume(entry: DownloadEntry) {
        entry.game?.let { installer.install(it, null) }
    }

    fun launchIntent(entry: DownloadEntry) = installer.launchIntent(entry.appId, entry.game?.androidBuild?.isVr)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
