package app.gameport.core.steam.session

import `in`.dragonbra.javasteam.steam.cdn.Client
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.steam.handlers.steamapps.PICSRequest
import `in`.dragonbra.javasteam.steam.handlers.steamcontent.SteamContent
import `in`.dragonbra.javasteam.types.KeyValue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.future.await

/** A depot of a game on one of its branches: what it weighs and which manifest is the current one. */
data class SteamDepot(
    val id: Int,
    val manifestId: Long,
    val installBytes: Long,
    val downloadBytes: Long,
    /** The language of a depot that holds only the voices and texts of one language (Steam's name for it, "french"); null for the other depots. */
    val language: String? = null,
)

/** A file of a depot, with its path as the depot gives it (forward slashes). */
data class DepotFile(val path: String, val size: Long)

/**
 * What Steam publishes about the files of a game of any platform, as the signed-in account sees it. GamePort reads it to download only the
 * depots a port needs; the Android library has its own reading for the Android builds.
 */
object SteamAppFiles {
    /**
     * The depots of [appId] that hold the files of a computer game on [branch]: those with a manifest on that branch, for Windows or for every
     * system, that are not extra content. Steam publishes the content of a game there, split as its makers wished.
     */
    suspend fun depots(session: SteamSession, appId: Int, branch: String): List<SteamDepot> {
        val tokens = session.apps.picsGetAccessTokens(listOf(appId), emptyList()).await().appTokens
        val info = session.apps.picsGetProductInfo(listOf(PICSRequest(appId, tokens[appId] ?: 0L)), emptyList()).await()
        val app = info.results.flatMap { it.apps.values }.firstOrNull { it.id == appId } ?: return emptyList()
        return app.keyValues["depots"].children.mapNotNull { depot ->
            val id = depot.name?.toIntOrNull() ?: return@mapNotNull null
            val manifest = depot["manifests"][branch]
            if (manifest == KeyValue.INVALID) return@mapNotNull null
            val systems = depot["config"]["oslist"].value.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (systems.isNotEmpty() && "windows" !in systems) return@mapNotNull null
            if (depot["dlcappid"].asInteger(0) > 0) return@mapNotNull null
            SteamDepot(id, manifest["gid"].asLong(), manifest["size"].asLong(), manifest["download"].asLong(), depot["config"]["language"].value?.trim()?.takeIf { it.isNotEmpty() })
        }.sortedBy { it.id }
    }

    /**
     * The files of each of [depots], read a few at a time and from the server that answered best, or null for a depot whose manifest could not
     * be read from any server. Reading them one by one took more than a minute for a game of fifteen depots.
     */
    suspend fun files(session: SteamSession, appId: Int, depots: List<SteamDepot>, branch: String): Map<Int, List<DepotFile>?> = coroutineScope {
        val content = session.client.getHandler(SteamContent::class.java) ?: return@coroutineScope depots.associate { it.id to null }
        val servers = content.getServersForSteamPipe(null, 8, this).await()
        // Not closed: the client shares the session's HTTP client, and closing it would stop every request GamePort makes afterwards.
        val cdn = Client(session.client)
        val gate = Semaphore(PARALLEL_MANIFESTS)
        val good = java.util.concurrent.atomic.AtomicInteger(0)
        depots.map { depot ->
            async {
                gate.withPermit {
                    val key = session.apps.getDepotDecryptionKey(depot.id, appId).await().depotKey
                    val code = content.getManifestRequestCode(depot.id, appId, depot.manifestId, branch, null, this).await()
                    val order = servers.indices.map { (good.get() + it) % servers.size }
                    for (index in order) {
                        try {
                            val manifest = cdn.downloadManifestFuture(depot.id, depot.manifestId, code, servers[index], key).await()
                            good.set(index)
                            return@withPermit depot.id to manifest.files.map { DepotFile(it.fileName.replace('\\', '/'), it.totalSize) }
                        } catch (_: Exception) {
                            // The next server.
                        }
                    }
                    depot.id to null
                }
            }
        }.awaitAll().toMap()
    }

    private const val PARALLEL_MANIFESTS = 4

    /**
     * Whether a licence of the signed-in account grants [appId], the family's included: through the licences and the apps each package grants,
     * as the library of games does, and not through the key of a depot (a depot shared by several games is given to an account that owns only
     * one of them, and the download of the other is refused then). Null when it could not be asked.
     */
    suspend fun owns(session: SteamSession, cacheStore: app.gameport.core.steam.cache.LibraryCacheStore, appId: Int): Boolean? =
        grantedApps(session, cacheStore)?.let { appId in it }

    /** Every app the licences of the signed-in account grant, the family's included, or null when it could not be asked. */
    suspend fun grantedApps(session: SteamSession, cacheStore: app.gameport.core.steam.cache.LibraryCacheStore): Set<Int>? {
        val licences = kotlinx.coroutines.withTimeoutOrNull(10_000L) { session.licenses.filterNotNull().first() } ?: return null
        val packageApps = HashMap(cacheStore.load(session.accountId)?.packageApps.orEmpty())
        val packages = licences.distinctBy { it.packageID }
        // The packages the library has not looked into yet (a licence got since): asked, so a game is not told missing for want of a look.
        val unknown = packages.filter { it.packageID !in packageApps }
        if (unknown.isNotEmpty()) {
            val asked = runCatching {
                unknown.chunked(200).forEach { chunk ->
                    val result = session.apps.picsGetProductInfo(emptyList(), chunk.map { PICSRequest(it.packageID, it.accessToken) }).await()
                    for (callback in result.results) for (pkg in callback.packages.values) {
                        packageApps[pkg.id] = pkg.keyValues["appids"].children.map { it.asInteger() }
                    }
                }
            }
            if (asked.isFailure) return null
        }
        return packages.flatMap { packageApps[it.packageID].orEmpty() }.toSet()
    }
}
