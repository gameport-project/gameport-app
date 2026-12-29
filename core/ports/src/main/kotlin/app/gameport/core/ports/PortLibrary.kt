package app.gameport.core.ports

import app.gameport.core.catalog.PortCatalog
import app.gameport.core.catalog.PortGame
import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.games
import app.gameport.core.catalog.neededSteam
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** A port installed on this device as the home and the downloads list it. [game] is set when the port plays several games and this is one of them. */
data class InstalledPortItem(val manifest: PortManifest, val game: PortGame?, val ready: Boolean, val hasUpdate: Boolean, /** It can be opened, and needs files only the player can bring. */ val canOpen: Boolean = ready,
    /** The version of the installed app, and the one of its newer release when there is one. Null when not known. */
    val version: String? = null, val availableVersion: String? = null) {
    val key: String get() = manifest.id + "/" + game?.sourceId.orEmpty()
}

/**
 * The ports installed on the device, one item per cover: the same everywhere the player sees them, as the games are. Installed is the app of the
 * port, ready is the app with the games the cover needs. A port that plays several games lists the games that are there, each on its own, and the
 * port itself when none is.
 */
@Singleton
class PortLibrary @Inject constructor(
    private val catalog: PortCatalog,
    private val installer: PortInstaller,
    private val updates: PortUpdates,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<List<InstalledPortItem>> = catalog.observe().map { it.all }.distinctUntilChanged().flatMapLatest { manifests ->
        combine(installer.observeInstalled(manifests), updates.updates, installer.phases) { ids, newer, _ -> ids to newer }.map { (ids, newer) ->
            manifests.filter { it.id in ids }.sortedBy { it.name.lowercase() }.flatMap { manifest ->
                val present = installer.gamesPresent(manifest)
                val hasUpdate = newer[manifest.id]?.any == true
                val games = manifest.games
                val version = installer.installedVersion(manifest)
                val available = availableVersion(newer[manifest.id]?.appTag, version)
                val provided = installer.toProvide(manifest, present).isEmpty()
                if (games.size > 1) {
                    val here = games.filter { it.sourceId in present && present.containsAll(manifest.neededSteam(it.sourceId)) }
                    if (here.isEmpty()) listOf(InstalledPortItem(manifest, null, false, hasUpdate, version = version, availableVersion = available)) else here.map { InstalledPortItem(manifest, it, provided, hasUpdate, canOpen = true, version = version, availableVersion = available) }
                } else {
                    val games = present.containsAll(manifest.neededSteam(null))
                    listOf(InstalledPortItem(manifest, null, games && provided, hasUpdate, canOpen = games, version = version, availableVersion = available))
                }
            }
        }
        // It looks at the files of each port.
    }.flowOn(Dispatchers.IO)
}
