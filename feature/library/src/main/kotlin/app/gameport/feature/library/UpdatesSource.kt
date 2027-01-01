package app.gameport.feature.library

import app.gameport.core.ports.forCard
import app.gameport.core.catalog.Compatibility
import app.gameport.core.catalog.forDevice
import app.gameport.core.ports.bringNewer
import app.gameport.core.ports.cardPlatform

import app.gameport.core.install.AppUpdater
import kotlinx.coroutines.flow.distinctUntilChanged
import app.gameport.core.model.inProgress
import app.gameport.core.install.GameUpdatesRepository
import app.gameport.core.model.AppUpdateState
import app.gameport.core.model.PatchAllInfo
import app.gameport.core.model.SteamConnection
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import app.gameport.core.catalog.PortGame
import app.gameport.core.catalog.games
import app.gameport.core.model.SteamImages
import app.gameport.core.catalog.inLanguage
import app.gameport.core.catalog.neededSteam
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** A port installed from the store, as the home shows it. [vr] and [flat] say in which tab it belongs. */
data class InstalledPort(
    val id: String,
    val name: String,
    val coverUrl: String?,
    val vr: Boolean,
    val flat: Boolean,
    val hasUpdate: Boolean = false,
    /** The game of a port that plays several, when this cover is one of them: the cover is then that game's. */
    val game: String? = null,
    val fallbackUrl: String? = null,
    /** Installed with the games it needs: it can be played. Otherwise a game is missing. */
    val ready: Boolean = true,
    /** The console its files come from, "pc" for any computer. */
    val platform: String? = null,
    /** The catalog lists it as tried on this device. */
    val verified: Boolean = false,
) {
    val key: String get() = id + "/" + game.orEmpty()
}

/** The installed games for which Steam published a newer build, as their names. */
interface UpdatesSource {
    fun observe(): Flow<List<String>>

    /** The ids of those games, to mark their covers. */
    fun observeIds(): Flow<Set<Int>> = flowOf(emptySet())

    /** The ids of the games whose update is going on: their cover shows a spinner instead of the mark. */
    fun observeUpdating(): Flow<Set<Int>> = flowOf(emptySet())

    /** How far each download has come, in percent. */
    fun observeProgress(): Flow<Map<Int, Int>> = flowOf(emptyMap())

    /** The games being downloaded or installed, and those whose install failed. */
    fun observeRunning(): Flow<Map<Int, CardRunning>> = flowOf(emptyMap())

    /** What the installer is doing with the ports. */
    fun observePortInstalls(): Flow<Map<String, app.gameport.core.ports.PortInstallState>> = flowOf(emptyMap())

    /** Brings what is newer for the installed port [id]. */
    fun updatePort(id: String) {}

    fun cancelPort(id: String) {}

    /** The version of GamePort itself that can be installed, if a newer one exists. */
    fun observeApp(): Flow<String?> = flowOf(null)

    /** How GamePort stands with Steam. */
    fun observeConnection(): Flow<SteamConnection> = flowOf(SteamConnection.ONLINE)

    /** How many installed games were patched by an older patcher, and where "patch all" stands. */
    fun observePatchAll(): Flow<PatchAllInfo> = flowOf(PatchAllInfo(0, null))

    /** How many games are being installed right now. */
    fun observeInstalling(): Flow<Int> = flowOf(0)

    /** The ports installed from the store: they are on the home next to the games. */
    fun observePorts(): Flow<List<InstalledPort>> = flowOf(emptyList())

    /** What starts the installed port [id], or null. */
    fun portLaunchIntent(id: String): android.content.Intent? = null

    /** Patches the games that are behind. */
    fun patchAll() {}

    /** Stops the run that is going on. */
    fun stopPatchAll() {}

    /** Closes the report of a run that ended. */
    fun clearPatchAll() {}

    /** Asks Steam again. */
    suspend fun check()
}

internal class InstalledGamesUpdatesSource @Inject constructor(
    private val updates: GameUpdatesRepository,
    private val app: AppUpdater,
    private val auth: app.gameport.core.steam.SteamAuthRepository,
    private val patching: app.gameport.core.sync.PatchAllCoordinator,
    private val installer: app.gameport.core.install.GameInstallRepository,
    private val ports: app.gameport.core.ports.PortInstaller,
    private val portLibrary: app.gameport.core.ports.PortLibrary,
    private val portUpdates: app.gameport.core.ports.PortUpdates,
    private val portCatalog: app.gameport.core.catalog.PortCatalog,
    private val device: app.gameport.core.device.DeviceProfile,
) : UpdatesSource {
    // The notice at the top of the home is for the updates to start: a game whose update is going on is not in it.
    override fun observe(): Flow<List<String>> = kotlinx.coroutines.flow.combine(updates.updates, installer.observeUpdating()) { list, running -> list.filter { it.appId !in running }.map { it.name } }

    override fun observeApp(): Flow<String?> = app.state.map { state ->
        (state as? AppUpdateState.Available)?.release?.version?.takeIf { app.canUpdateInPlace }
    }

    // An update that is going on is not offered again.
    override fun observeIds(): Flow<Set<Int>> = kotlinx.coroutines.flow.combine(updates.updates, installer.observeUpdating()) { list, running -> list.map { it.appId }.toSet() - running }

    override fun observeUpdating(): Flow<Set<Int>> = installer.observeUpdating()

    override fun observeProgress(): Flow<Map<Int, Int>> = installer.observeAll().map { games ->
        games.mapNotNull { (appId, state) -> (state as? app.gameport.core.model.InstallState.Downloading)?.let { appId to (it.progress * 100).toInt() } }.toMap()
    }.distinctUntilChanged()

    // To the whole percent: what a download does between two of them redraws nothing.
    override fun observeRunning(): Flow<Map<Int, CardRunning>> = installer.observeAll().map { games ->
        games.mapNotNull { (appId, state) -> state.toCardRunning(installer.isRepatching(appId), installer::hasInstallConfirmation)?.let { appId to it } }.toMap()
    }.distinctUntilChanged()

    override fun observePortInstalls(): Flow<Map<String, app.gameport.core.ports.PortInstallState>> =
        ports.states.map { states -> states.mapValues { it.value.forCard() } }.distinctUntilChanged()

    override fun updatePort(id: String) {
        val manifest = installedManifests[id] ?: return
        portUpdates.updates.value[id]?.let { ports.bringNewer(manifest, device.vrPlatform?.id, it) }
    }

    override fun cancelPort(id: String) = ports.cancel(id)

    override fun observeConnection(): Flow<SteamConnection> = auth.connection

    override fun observePatchAll(): Flow<PatchAllInfo> = patching.observe()

    // The ports being installed count with the games: both are on the downloads page.
    override fun observeInstalling(): Flow<Int> = kotlinx.coroutines.flow.combine(installer.observeAll(), ports.states) { games, portStates ->
        games.values.count { it.inProgress } + portStates.values.count { it !is app.gameport.core.ports.PortInstallState.Failed }
    }.distinctUntilChanged()

    // The same list as the downloads page: installed is the app of the port, ready is the app with the games the cover needs.
    private val installedManifests = java.util.concurrent.ConcurrentHashMap<String, app.gameport.core.catalog.PortManifest>()

    override fun portLaunchIntent(id: String): android.content.Intent? = installedManifests[id]?.let { ports.launchIntent(it, device.isHeadset) }

    override fun observePorts(): Flow<List<InstalledPort>> = kotlinx.coroutines.flow.combine(portLibrary.observe(), portCatalog.observe()) { items, load ->
        val verified = load.forDevice(device.vrPlatform?.id, device.countedModel).filter { it.compatibility == Compatibility.VERIFIED }.map { it.manifest.id }.toSet()
        items.map { item ->
            val manifest = item.manifest
            val game = item.game
            installedManifests[manifest.id] = manifest
            InstalledPort(
                id = manifest.id, name = game?.name?.inLanguage(java.util.Locale.getDefault().language) ?: manifest.name,
                coverUrl = if (game != null) SteamImages.asset(game.appId, "library_600x900.jpg") else manifest.media.cover?.url,
                vr = "vr" in manifest.formFactors, flat = "flat" in manifest.formFactors, hasUpdate = item.hasUpdate,
                game = game?.sourceId, fallbackUrl = game?.let { SteamImages.asset(it.appId, "header.jpg") }, ready = item.ready,
                platform = manifest.cardPlatform(), verified = manifest.id in verified,
            )
        }
    }

    override fun patchAll() = patching.patchAll()

    override fun stopPatchAll() = patching.stop()

    override fun clearPatchAll() = patching.clear()

    // The ports are looked at with the games: the files of their games each time, their app when the time chosen for ports has passed.
    override suspend fun check() {
        updates.check()
        runCatching { portCatalog.refresh() }
        runCatching { portUpdates.check(device.vrPlatform?.id) }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class UpdatesModule {
    @Binds
    abstract fun bindUpdatesSource(impl: InstalledGamesUpdatesSource): UpdatesSource
}
