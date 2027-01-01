package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.SteamAppFiles
import app.gameport.core.steam.session.SteamSessionHolder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** How much the files of a game of Steam take, from what Steam says of the app, as on the page of a game. */
@Singleton
class PortFileSizes @Inject constructor(
    private val sessions: SteamSessionHolder,
    private val auth: SteamAuthRepository,
    private val settings: UserSettings,
) {
    /**
     * The most the files of [sources] can take: the depots an install would look into, in the language of the player. The port may read only part of them. Null when one of
     * them cannot be told (not from Steam, signed out, offline).
     */
    suspend fun atMost(sources: List<DataSource>): Long? {
        if (sources.isEmpty()) return null
        runCatching { auth.restoreSession() }
        val session = sessions.current.value ?: return null
        val language = SteamLanguage.chosen(settings.gameLanguage.value, java.util.Locale.getDefault().language)
        return sources.map { source ->
            val appId = source.appId?.takeIf { source.type == "steam" } ?: return null
            val depots = try {
                SteamAppFiles.depots(session, appId, source.branch ?: "public", shared = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return null
            }
            val own = depots.filter { !it.lowViolence && it.sharedFrom == null }
            val spoken = DepotChoice.language(own, language)
            val taken = DepotChoice.hinted(depots, source.depots, spoken) ?: own.filter { it.language == null || it.language == spoken }
            taken.sumOf { it.installBytes }.takeIf { it > 0 } ?: return null
        }.sum()
    }
}
