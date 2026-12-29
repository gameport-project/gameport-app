package app.gameport.core.ports

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** What GamePort has already put where each port reads it: the ids of the sources fetched, by port. */
@Singleton
class PortDataStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("gameport_ports", Context.MODE_PRIVATE)

    fun fetched(portId: String): Set<String> = prefs.getStringSet(portId, emptySet()).orEmpty()

    fun markFetched(portId: String, sourceId: String) {
        // Written at once: what says that the files were still being placed is removed right after.
        prefs.edit().putStringSet(portId, fetched(portId) + sourceId).commit()
    }

    private val pending = context.getSharedPreferences("gameport_ports_pending", Context.MODE_PRIVATE)

    /** An install the player asked for, kept until it ends, so it goes on after GamePort was closed. */
    data class Pending(val portId: String, val platformId: String?, val chosen: Set<String>, val filesOnly: Boolean, val refresh: Boolean = false) {
        /** This request, not done yet, and [other], asked for meanwhile: the app of the port is left out only if neither wants it. */
        fun with(other: Pending) = copy(platformId = platformId ?: other.platformId, chosen = chosen + other.chosen, filesOnly = filesOnly && other.filesOnly, refresh = refresh || other.refresh)
    }

    fun pendingOf(portId: String): Pending? = pending().firstOrNull { it.portId == portId }

    fun markPending(request: Pending) {
        pending.edit().putString(request.portId, listOf(request.platformId.orEmpty(), request.chosen.joinToString(","), request.filesOnly.toString(), request.refresh.toString()).joinToString("|")).apply()
    }

    fun clearPending(portId: String) {
        pending.edit().remove(portId).apply()
    }

    fun pending(): List<Pending> = pending.all.mapNotNull { (id, value) ->
        val parts = (value as? String)?.split("|") ?: return@mapNotNull null
        if (parts.size < 3) return@mapNotNull null
        Pending(id, parts[0].ifEmpty { null }, parts[1].split(",").filter { it.isNotEmpty() }.toSet(), parts[2] == "true", parts.getOrNull(3) == "true")
    }

    fun forget(portId: String) {
        prefs.edit().remove(portId).apply()
    }

    private val versions = context.getSharedPreferences("gameport_ports_versions", Context.MODE_PRIVATE)

    /** The files of the game were downloaded, or began to be, by a GamePort that writes down what it places (see [PlacementJournal]), and are not all placed yet. */
    fun isStaging(portId: String, sourceId: String): Boolean = versions.getBoolean("staging.$portId.$sourceId", false)

    fun setStaging(portId: String, sourceId: String, staging: Boolean) = versions.edit().putBoolean("staging.$portId.$sourceId", staging).apply()

    /** What the app of a port was installed from (the identity of its release file on GitHub), and the latest one seen since. */
    fun apkInstalled(portId: String): String? = versions.getString("apk.$portId", null)

    fun apkLatest(portId: String): String? = versions.getString("apk.latest.$portId", null)

    fun setApkInstalled(portId: String, key: String) = versions.edit().putString("apk.$portId", key).apply()

    /** The tag of the release the latest app seen comes from, or null when it was not written down. */
    fun apkLatestTag(portId: String): String? = versions.getString("apk.latest.tag.$portId", null)

    fun setApkLatest(portId: String, key: String, tag: String) = versions.edit().putString("apk.latest.$portId", key).putString("apk.latest.tag.$portId", tag).apply()

    /** The app of the port comes from a release its author calls a pre-release. */
    fun isPreRelease(portId: String): Boolean = versions.getBoolean("apk.pre.$portId", false)

    fun setPreRelease(portId: String, pre: Boolean) = versions.edit().putBoolean("apk.pre.$portId", pre).apply()

    /** The latest release of [repo] did not have the app of a port the last time, its list of releases did: the list is asked for at once, for one request and not two. */
    fun needsReleaseList(repo: String): Boolean = versions.getBoolean("releases.$repo", false)

    fun setNeedsReleaseList(repo: String, needed: Boolean) = versions.edit().putBoolean("releases.$repo", needed).apply()

    /** The manifest of each depot a game of a port was fetched from, and the latest seen since: `depot:manifest` pairs. */
    fun depotsInstalled(portId: String, sourceId: String): Map<Int, Long> = readDepots("depots.$portId.$sourceId")

    fun depotsLatest(portId: String, sourceId: String): Map<Int, Long> = readDepots("depots.latest.$portId.$sourceId")

    fun setDepotsInstalled(portId: String, sourceId: String, depots: Map<Int, Long>) = writeDepots("depots.$portId.$sourceId", depots)

    fun setDepotsLatest(portId: String, sourceId: String, depots: Map<Int, Long>) = writeDepots("depots.latest.$portId.$sourceId", depots)

    private fun readDepots(key: String): Map<Int, Long> = versions.getString(key, null).orEmpty().split(",").mapNotNull {
        val (depot, manifest) = it.split(":").takeIf { parts -> parts.size == 2 } ?: return@mapNotNull null
        (depot.toIntOrNull() ?: return@mapNotNull null) to (manifest.toLongOrNull() ?: return@mapNotNull null)
    }.toMap()

    private fun writeDepots(key: String, depots: Map<Int, Long>) = versions.edit().putString(key, depots.entries.joinToString(",") { "${it.key}:${it.value}" }).apply()

    /** When the apps of the ports were last looked at on GitHub. */
    var lastAppCheck: Long
        get() = versions.getLong("apk.checked", 0L)
        set(value) { versions.edit().putLong("apk.checked", value).apply() }

    private val placedDir = java.io.File(context.filesDir, "ports-placed")
    private val placedCache = java.util.concurrent.ConcurrentHashMap<String, List<Pair<String, Long>>>()

    private fun placedFile(portId: String, sourceId: String) = java.io.File(placedDir, OwnedFolders.noteName(portId, sourceId) + ".txt")

    /** The files put where a port reads them for one game, with their sizes, to tell later whether they are all still there and whole. */
    fun recordPlaced(portId: String, sourceId: String, files: List<Pair<String, Long>>) {
        placedDir.mkdirs()
        placedFile(portId, sourceId).writeText(files.joinToString("\n") { "${it.second}\t${it.first}" })
        placedCache["$portId.$sourceId"] = files
    }

    /** What was recorded for the game, or null when nothing was (it was placed before sizes were recorded). */
    fun placed(portId: String, sourceId: String): List<Pair<String, Long>>? = placedCache.getOrPut("$portId.$sourceId") {
        val file = placedFile(portId, sourceId)
        if (!file.isFile) return null
        file.readLines().mapNotNull { line -> line.split("\t", limit = 2).takeIf { it.size == 2 }?.let { it[1] to (it[0].toLongOrNull() ?: return@mapNotNull null) } }
    }.takeIf { it.isNotEmpty() }

    fun forgetPlaced(portId: String, sourceId: String) {
        placedCache.remove("$portId.$sourceId")
        placedFile(portId, sourceId).delete()
    }

    /** Where the files of a game of a port came from: `steam` (downloaded by GamePort) or `manual` (brought by the player). Null when unknown. */
    fun origin(portId: String, sourceId: String): String? = versions.getString("origin.$portId.$sourceId", null)

    fun setOrigin(portId: String, sourceId: String, origin: String) = versions.edit().putString("origin.$portId.$sourceId", origin).apply()
}
