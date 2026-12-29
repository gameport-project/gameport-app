package app.gameport.core.ports

import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.cache.LibraryCacheStore
import app.gameport.core.steam.session.SteamAppFiles
import app.gameport.core.steam.session.SteamSessionHolder
import javax.inject.Inject
import javax.inject.Singleton

/** Tells whether the Steam account has the games a port needs, the library of the family included, through its licences. */
@Singleton
class PortOwnership @Inject constructor(
    private val sessions: SteamSessionHolder,
    private val auth: SteamAuthRepository,
    private val cacheStore: LibraryCacheStore,
) {
    @Volatile private var granted: Set<Int>? = null
    @Volatile private var grantedAt = 0L

    /** Every app the account has, kept a minute so a page and a store asking one after the other ask Steam once. Null when there is no answer (signed out, offline). */
    suspend fun apps(): Set<Int>? {
        granted?.takeIf { System.currentTimeMillis() - grantedAt < KEEP_MS }?.let { return it }
        runCatching { auth.restoreSession() }
        val session = sessions.current.value ?: return null
        val answer = SteamAppFiles.grantedApps(session, cacheStore) ?: return null
        granted = answer
        grantedAt = System.currentTimeMillis()
        return answer
    }

    /** True when a licence of the account grants [appId], false when none does, null when there is no answer. */
    suspend fun owns(appId: Int, @Suppress("UNUSED_PARAMETER") branch: String = "public"): Boolean? = apps()?.let { appId in it }

    private companion object {
        const val KEEP_MS = 60_000L
    }
}
