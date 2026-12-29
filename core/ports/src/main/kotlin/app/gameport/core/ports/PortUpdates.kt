package app.gameport.core.ports

import android.util.Log
import app.gameport.core.catalog.PortCatalog
import app.gameport.core.catalog.PortManifest
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.SteamAppFiles
import app.gameport.core.steam.session.SteamSessionHolder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What is newer for an installed port: its app on GitHub, and the games whose files Steam has a newer build of. */
data class PortUpdate(
    val app: Boolean = false,
    val games: Set<String> = emptySet(),
    val voices: Set<String> = emptySet(),
    /** The tag of the release of the newer app, when [app] and it is known. */
    val appTag: String? = null,
) {
    val any: Boolean get() = app || games.isNotEmpty()
}

/**
 * Finds out which installed ports have something newer. The app of a port is looked at on GitHub when the player's chosen time (12 hours
 * unless changed) has passed; the files of its games are looked at with those of the games, each time the library opens. A port installed
 * before its versions were recorded is taken as up to date the first time it is seen, so nothing is flagged wrongly.
 */
@Singleton
class PortUpdates @Inject constructor(
    private val catalog: PortCatalog,
    private val installer: PortInstaller,
    private val store: PortDataStore,
    private val sessions: SteamSessionHolder,
    private val auth: SteamAuthRepository,
    private val settings: UserSettings,
) {
    private val _updates = MutableStateFlow<Map<String, PortUpdate>>(emptyMap())

    /** The ports with something newer, by port id. */
    val updates: StateFlow<Map<String, PortUpdate>> = _updates.asStateFlow()

    init {
        // An install that ends (or begins) changes what is recorded: the flags are read again, without asking anyone.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            installer.states.map { it.keys }.distinctUntilChanged().collect { runCatching { refresh() } }
        }
    }

    private suspend fun installed(): List<PortManifest> = catalog.load().ports.filter(installer::isInstalled)

    /** Looks at the apps on GitHub if the chosen time has passed (or [force]d), and the files of the games on Steam. */
    suspend fun check(platformId: String?, force: Boolean = false) {
        val ports = installed()
        val hours = settings.portUpdateCheckHours.value
        val due = force || (hours > 0 && System.currentTimeMillis() - store.lastAppCheck >= hours * HOUR_MS)
        if (!auth.offline.value) {
            if (due) {
                var answered = false
                for (port in ports) {
                    val asset = when (val found = installer.lookUpApp(port, platformId)) {
                        is ReleaseLookup.Found -> found.asset
                        ReleaseLookup.Limited -> break
                        else -> continue
                    }
                    answered = true
                    val key = PortInstaller.releaseKey(asset)
                    store.setApkLatest(port.id, key, asset.tag)
                    if (store.apkInstalled(port.id) == null) store.setApkInstalled(port.id, key)
                }
                if (answered || ports.isEmpty()) store.lastAppCheck = System.currentTimeMillis()
            }
            checkGames(ports)
        }
        refresh(ports)
    }

    private suspend fun checkGames(ports: List<PortManifest>) {
        val session = sessions.current.value ?: return
        for (port in ports) {
            val present = installer.gamesPresent(port)
            for (source in port.data?.sources.orEmpty().filter { it.type == "steam" && it.id in present }) {
                val recorded = store.depotsInstalled(port.id, source.id)
                val appId = source.appId ?: continue
                val current = runCatching { SteamAppFiles.depots(session, appId, source.branch ?: "public") }
                    .onFailure { Log.w(TAG, "look at ${source.id} failed", it) }.getOrNull() ?: continue
                val voices = SteamLanguage.chosen(settings.gameLanguage.value, java.util.Locale.getDefault().language)
                // One of them can be lent by another app: looked for there only then.
                val lent = if (recorded.keys.any { id -> current.none { it.id == id } }) runCatching { SteamAppFiles.depots(session, appId, source.branch ?: "public", shared = true) }.getOrDefault(emptyList()).filter { it.id in recorded && it.sharedFrom != null } else emptyList()
                // Not the content with less violence, that an earlier GamePort could take: it is no longer fetched, and would be shown as newer for ever.
                // The depots it was fetched from, and the voices of the player's language (a game placed without them has them to add).
                val latest = (current + lent).filterNot { it.lowViolence }.filter { it.id in recorded.keys.ifEmpty { source.depots.toSet() } || (voices != null && it.language == voices) }.associate { it.id to it.manifestId }
                if (latest.isEmpty()) continue
                store.setDepotsLatest(port.id, source.id, latest)
                if (recorded.isEmpty()) store.setDepotsInstalled(port.id, source.id, latest)
            }
        }
    }

    /** Recomputes the flags from what is recorded, without asking anyone: after an install, an update is no longer flagged. */
    suspend fun refresh(ports: List<PortManifest>? = null) {
        val list = ports ?: installed()
        _updates.value = list.mapNotNull { port ->
            val app = store.apkInstalled(port.id)?.let { it != store.apkLatest(port.id) && store.apkLatest(port.id) != null } == true
            val steam = port.data?.sources.orEmpty().filter { it.type == "steam" }
            // Newer: a depot it was fetched from has a newer version. Only to add: the voices of the player's language, not fetched with it.
            val changed = steam.filter { source ->
                val installedDepots = store.depotsInstalled(port.id, source.id)
                val latest = store.depotsLatest(port.id, source.id)
                installedDepots.any { (depot, manifest) -> latest[depot]?.let { it != 0L && it != manifest } == true }
            }.map { it.id }.toSet()
            val toAdd = steam.filter { source ->
                val installedDepots = store.depotsInstalled(port.id, source.id)
                installedDepots.isNotEmpty() && store.depotsLatest(port.id, source.id).keys.any { it !in installedDepots.keys }
            }.map { it.id }.toSet()
            val games = changed + toAdd
            val voices = toAdd - changed
            PortUpdate(app, games, voices, appTag = if (app) store.apkLatestTag(port.id) else null).takeIf { it.any }?.let { port.id to it }
        }.toMap()
    }

    private companion object {
        const val TAG = "GPPortUpdates"
        const val HOUR_MS = 3_600_000L
    }
}
