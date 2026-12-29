package app.gameport.core.steam.session

import `in`.dragonbra.javasteam.steam.cdn.Client
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.steam.handlers.steamapps.PICSRequest
import `in`.dragonbra.javasteam.steam.handlers.steamcontent.SteamContent
import `in`.dragonbra.javasteam.types.KeyValue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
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
    /** The app the depot belongs to, when it is another one that lends it: Episode One's files, which Episode Two reads too. */
    val sharedFrom: Int? = null,
    /** It holds the content with less violence, that Steam gives in some countries in the place of the usual one. */
    val lowViolence: Boolean = false,
)

/** A file of a depot, with its path as the depot gives it (forward slashes). */
data class DepotFile(val path: String, val size: Long)

/** What Steam says when it is asked for the files of a depot. */
sealed interface DepotListing {
    data class Files(val files: List<DepotFile>) : DepotListing

    /** The account is not given this depot. */
    data object Refused : DepotListing

    /** There was no answer, or no server gave the list: it may be there another time. */
    data object Unreadable : DepotListing
}

/**
 * What Steam publishes about the files of a game of any platform, as the signed-in account sees it. GamePort reads it to download only the
 * depots a port needs; the Android library has its own reading for the Android builds.
 */
object SteamAppFiles {
    /**
     * The depots of [appId] that hold the files of a computer game on [branch]: those with a manifest on that branch, for Windows or for every
     * system, that are not extra content. Steam publishes the content of a game there, split as its makers wished. With [shared], those other apps lend it come after its own
     * ([SteamDepot.sharedFrom]): whether the account is given them is only known when they are asked for.
     */
    suspend fun depots(session: SteamSession, appId: Int, branch: String, shared: Boolean = false): List<SteamDepot> {
        val app = productInfo(session, listOf(appId))[appId] ?: return emptyList()
        val own = ownDepots(app, branch)
        if (!shared) return own
        val lent = lentDepots(app, appId)
        if (lent.isEmpty()) return own
        val owners = productInfo(session, lent.values.distinct())
        return own + lent.values.distinct().flatMap { owner ->
            val section = owners[owner] ?: return@flatMap emptyList()
            // An app that lends a depot does not always have the branch of the one that borrows it.
            val there = ownDepots(section, branch).associateBy { it.id }
            val usual = ownDepots(section, "public").associateBy { it.id }
            lent.filterValues { it == owner }.keys.mapNotNull { id -> (there[id] ?: usual[id])?.copy(sharedFrom = owner) }
        }.sortedBy { it.id }
    }

    private suspend fun productInfo(session: SteamSession, appIds: List<Int>): Map<Int, KeyValue> {
        val tokens = session.apps.picsGetAccessTokens(appIds, emptyList()).await().appTokens
        val info = session.apps.picsGetProductInfo(appIds.map { PICSRequest(it, tokens[it] ?: 0L) }, emptyList()).await()
        return info.results.flatMap { it.apps.values }.associate { it.id to it.keyValues }
    }

    internal fun ownDepots(app: KeyValue, branch: String): List<SteamDepot> = app["depots"].children.mapNotNull { depot ->
        val id = depot.name?.toIntOrNull() ?: return@mapNotNull null
        val manifest = depot["manifests"][branch]
        if (manifest == KeyValue.INVALID || !isForWindows(depot)) return@mapNotNull null
        SteamDepot(id, manifest["gid"].asLong(), manifest["size"].asLong(), manifest["download"].asLong(), depot["config"]["language"].value?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }, lowViolence = isLowViolence(depot))
    }.sortedBy { it.id }

    /**
     * The depots [app] only names, with the app that has them. Steam marks those of the runtimes of Windows games with a `sharedinstall` of 1, and those that hold files of the
     * game (Episode One's for Episode Two, Half-Life's for Counter-Strike) with 2: only the first are left out. So is the content with less violence, that Steam gives in
     * some countries in the place of the usual one.
     */
    internal fun lentDepots(app: KeyValue, appId: Int): Map<Int, Int> = app["depots"].children.mapNotNull { depot ->
        val id = depot.name?.toIntOrNull() ?: return@mapNotNull null
        val owner = depot["depotfromapp"].asInteger(0)
        if (owner <= 0 || owner == appId || depot["manifests"] != KeyValue.INVALID || depot["sharedinstall"].asInteger(0) == RUNTIME || owner == RUNTIMES_APP || isLowViolence(depot) || !isForWindows(depot)) null else id to owner
    }.toMap()

    private fun isLowViolence(depot: KeyValue): Boolean = depot["config"]["lowviolence"].asInteger(0) > 0

    private fun isForWindows(depot: KeyValue): Boolean {
        val systems = depot["config"]["oslist"].value.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return (systems.isEmpty() || "windows" in systems) && depot["dlcappid"].asInteger(0) <= 0
    }

    /**
     * The files of each of [depots], read a few at a time and from the server that answered best. Reading them one by one took more than a minute for a game of fifteen
     * depots. One that is refused or cannot be read says so, and takes nothing from the others.
     */
    suspend fun listings(session: SteamSession, appId: Int, depots: Collection<SteamDepot>, branch: String): Map<SteamDepot, DepotListing> = coroutineScope {
        val unreadable = depots.associateWith { DepotListing.Unreadable }
        if (depots.isEmpty()) return@coroutineScope unreadable
        val content = session.client.getHandler(SteamContent::class.java) ?: return@coroutineScope unreadable
        val servers = orNull { supervisorScope { content.getServersForSteamPipe(null, 8, this).await() } }.orEmpty()
        if (servers.isEmpty()) return@coroutineScope unreadable
        // Not closed: the client shares the session's HTTP client, and closing it would stop every request GamePort makes afterwards.
        val cdn = Client(session.client)
        val gate = Semaphore(PARALLEL_MANIFESTS)
        val good = java.util.concurrent.atomic.AtomicInteger(0)
        depots.map { depot ->
            async {
                gate.withPermit {
                    val answer = orNull { session.apps.getDepotDecryptionKey(depot.id, appId).await() } ?: return@withPermit depot to DepotListing.Unreadable
                    if (answer.result == EResult.AccessDenied) return@withPermit depot to DepotListing.Refused
                    val code = orNull { supervisorScope { content.getManifestRequestCode(depot.id, depot.sharedFrom ?: appId, depot.manifestId, branch, null, this).await() } }
                        ?: return@withPermit depot to DepotListing.Unreadable
                    val order = servers.indices.map { (good.get() + it) % servers.size }
                    for (index in order) {
                        val manifest = orNull { cdn.downloadManifestFuture(depot.id, depot.manifestId, code, servers[index], answer.depotKey).await() } ?: continue
                        good.set(index)
                        return@withPermit depot to DepotListing.Files(manifest.files.map { DepotFile(it.fileName.replace('\\', '/'), it.totalSize) })
                    }
                    depot to DepotListing.Unreadable
                }
            }
        }.awaitAll().toMap()
    }

    /** What [ask] gives, or null when it fails. JavaSteam cancels what it was asked when the connection drops: only the cancellation of the caller stops it. */
    private suspend fun <T : Any> orNull(ask: suspend () -> T): T? = try {
        ask()
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        null
    }

    private const val PARALLEL_MANIFESTS = 4

    /** Steam's app for the runtimes of Windows games, and how a depot of it is marked. */
    private const val RUNTIMES_APP = 228980
    private const val RUNTIME = 1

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
