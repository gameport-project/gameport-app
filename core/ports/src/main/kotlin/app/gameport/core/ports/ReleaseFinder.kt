package app.gameport.core.ports

import java.io.IOException

internal class HttpError(val code: Int) : IOException("HTTP $code")

/** Asks GitHub which release of a project has the app of a port, with as few requests as it takes: a device without an account is given few of them an hour. */
internal class ReleaseFinder(private val fetch: suspend (String) -> String) {
    /**
     * The latest release first, then the list of them when it does not have the file. [listOnly]: that was so the last time, and the list alone is asked for; [remember] is
     * told what to do the next time.
     */
    suspend fun find(repo: String, pattern: String, listOnly: Boolean, remember: (Boolean) -> Unit = {}): ReleaseLookup {
        val base = "https://api.github.com/repos/$repo/releases"
        return try {
            if (!listOnly) {
                val latest = try { fetch("$base/latest") } catch (e: HttpError) { if (e.code == 404) null else throw e }
                latest?.let { ReleaseAssets.select(it, pattern) }?.let { return ReleaseLookup.Found(it) }
            }
            val asset = ReleaseAssets.selectFromList(fetch("$base?per_page=$RELEASES_READ"), pattern)
            remember(asset != null)
            asset?.let(ReleaseLookup::Found) ?: ReleaseLookup.None
        } catch (e: HttpError) {
            when (e.code) {
                403, 429 -> ReleaseLookup.Limited
                404 -> ReleaseLookup.None
                else -> ReleaseLookup.Offline
            }
        } catch (e: IOException) {
            ReleaseLookup.Offline
        }
    }

    private companion object {
        const val RELEASES_READ = 100
    }
}
