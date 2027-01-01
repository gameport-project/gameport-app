package app.gameport.core.catalog

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What came of looking for a newer list of ports. */
sealed interface PortListRefresh {
    /** The list was looked at not long ago, or the network gave no answer a moment ago: nobody was asked. */
    data object NotDue : PortListRefresh

    data class UpToDate(val count: Int) : PortListRefresh

    data class Updated(val count: Int, val added: Int, val removed: Int) : PortListRefresh

    /** The list shown is still the one that was there. */
    data class Failed(val reason: Reason) : PortListRefresh

    enum class Reason { NO_ANSWER, NOT_A_LIST, NOT_SAVED }
}

/**
 * The catalog of the community ports. The files published in the catalog repository are kept in the files of the app and read from there; the copy the app carries is
 * what shows until they were first downloaded, and again when an update of the app brings another one, which an older download must not hide.
 *
 * The files are kept by their fingerprint, and the list that names them is written last, in one step: whatever stops a download, the list of before is still whole, and
 * what was downloaded serves the next time.
 */
@Singleton
class PortCatalog internal constructor(
    private val folder: File,
    /** A file of the copy the app carries, by its path in the catalog. */
    private val carried: (String) -> ByteArray?,
    private val transport: CatalogTransport,
    private val now: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = { Log.i(TAG, it) },
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        folder = File(context.filesDir, "port-catalog"),
        carried = { path -> runCatching { context.assets.open("$CARRIED/$path").use { it.readBytes() } }.getOrNull() },
        transport = HttpCatalogTransport(maxBytes = CatalogLoader.MAX_INDEX_BYTES),
    )

    /** The list in use, as it is kept. [carried] is the fingerprint of the index the app carried then, with the format it could read: another one means that the app was updated. */
    @Serializable
    private data class Kept(
        val ports: List<IndexEntry>,
        val withdrawn: List<IndexEntry> = emptyList(),
        val carried: String,
        val checkedAt: Long = 0L,
        val etag: String? = null,
    )

    private class Carried(val fingerprint: String, val index: CatalogIndex?) {
        val byId = index?.ports.orEmpty().associateBy { it.id }
        val bySha = index?.ports.orEmpty().associateBy { it.sha256.lowercase() }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val keptFile = File(folder, "list.json")
    private val manifests = File(folder, "manifests")

    private val lock = Mutex()
    private val refreshing = Mutex()
    private val current = MutableStateFlow<CatalogLoad?>(null)
    private var kept: Kept? = null

    /** A file of the list is not there or is damaged: it is downloaded again whatever the time. */
    @Volatile private var incomplete = false
    @Volatile private var failedAt = 0L

    private val ownCopy by lazy {
        val text = carried(INDEX)
        // With what this version can read: one that reads more looks again at what an older one left out.
        // "+sizes": a list kept by a version that did not read the sizes has the tag of an index that may have them.
        Carried(ManifestValidator.SUPPORTED_SCHEMA.toString() + "+sizes:" + text?.let(CatalogLoader::sha256).orEmpty(), text?.decodeToString()?.let(CatalogLoader::index))
    }
    /** The versions of the published manifests that the copy the app carries corrects, by port. */
    private val replaced: Map<String, List<String>> by lazy {
        carried(REPLACED)?.let { runCatching { json.decodeFromString<Map<String, List<String>>>(it.decodeToString()) }.getOrNull() }.orEmpty()
    }
    private val ownPictures by lazy {
        ownCopy.index?.ports.orEmpty().mapNotNull { (CatalogLoader.read(it, carried(it.path)) as? CatalogLoader.Read.Port)?.manifest }.flatMap(::pictures).map { it.path to it.sha256 }.toSet()
    }

    /** The list in use: what is on the device, without asking anyone. */
    suspend fun load(): CatalogLoad = current.value ?: withContext(Dispatchers.IO) { lock.withLock { current.value ?: opened().also { current.value = it } } }

    /** The list in use, then each one that takes its place. */
    fun observe(): Flow<CatalogLoad> = flow {
        load()
        emitAll(current.filterNotNull())
    }

    /** The size of the file [pattern] names for the port [id], as the index of the list in use gives it, or null. Nobody is asked. */
    suspend fun appSize(id: String, pattern: String): Long? {
        load()
        return lock.withLock { kept?.ports?.firstOrNull { it.id == id }?.sizes?.get(pattern)?.takeIf { it > 0 } }
    }

    /** Whatever the files on the device hold, there is a list, even an empty one. */
    private fun opened(): CatalogLoad = try {
        open()
    } catch (e: Exception) {
        log("the list could not be read: $e")
        CatalogLoad(emptyList(), listOf(SkippedPort("*", "the list could not be read: ${e.message}")))
    }

    private fun open(): CatalogLoad {
        val before = runCatching { json.decodeFromString(Kept.serializer(), keptFile.readText()) }.getOrNull()?.let { it.copy(ports = it.ports.filter(::isSound), withdrawn = it.withdrawn.filter(::isSound)) }
        val list = before?.takeIf { it.carried == ownCopy.fingerprint && it.ports.isNotEmpty() } ?: run {
            // Nothing downloaded yet, or an app updated since: its own copy, looked at again on the network right away.
            // The ports of the last download it does not carry stay listed: only a list that was downloaded says that one was withdrawn.
            val own = ownCopy.index?.ports.orEmpty().filter(::isSound)
            val ports = own + before?.ports.orEmpty().filter { known -> own.none { it.id == known.id } }
            Kept(ports, withdrawnBy(ports, before), ownCopy.fingerprint).also { fresh ->
                runCatching {
                    ports.forEach { entry -> carried(entry.path)?.let { store(entry, it) } }
                    save(fresh)
                }.onFailure { log("the list could not be kept: $it") }
            }
        }
        kept = list
        return read(list)
    }

    private fun read(list: Kept): CatalogLoad {
        incomplete = false
        val ports = mutableListOf<PortManifest>()
        val skipped = mutableListOf<SkippedPort>()
        for (entry in list.ports) {
            val bytes = bytesOf(entry)
            if (bytes == null) incomplete = true
            val read = CatalogLoader.read(entry, bytes)
            if (read is CatalogLoader.Read.Port) { ports += shown(read.manifest); continue }
            val reason = (read as CatalogLoader.Read.Refused).reason
            // The version of it the app carries, rather than none.
            val own = ownCopy.byId[entry.id]?.let { CatalogLoader.read(it, carried(it.path)) as? CatalogLoader.Read.Port }
            log("port ${entry.id}: $reason" + if (own != null) ", the one the app carries is used" else ", left out")
            if (own != null) ports += shown(own.manifest) else skipped += SkippedPort(entry.id, reason)
        }
        val withdrawn = list.withdrawn.mapNotNull { (CatalogLoader.read(it, bytesOf(it)) as? CatalogLoader.Read.Port)?.manifest?.let(::shown) }
        if (ownCopy.index == null && list.ports.isEmpty()) return CatalogLoad(emptyList(), listOf(SkippedPort("*", "the catalog the app carries cannot be read")), withdrawn)
        return CatalogLoad(ports, skipped, withdrawn)
    }

    /** The file of [entry], whole, or null. */
    private fun bytesOf(entry: IndexEntry): ByteArray? {
        val sha = entry.sha256.lowercase()
        return fileOf(entry).takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }?.takeIf { CatalogLoader.sha256(it) == sha }
            ?: ownCopy.bySha[sha]?.let { carried(it.path) }?.takeIf { CatalogLoader.sha256(it) == sha }
    }

    private fun fileOf(entry: IndexEntry) = File(manifests, entry.sha256.lowercase() + ".json")

    private fun store(entry: IndexEntry, bytes: ByteArray) = write(fileOf(entry), bytes)

    private fun save(list: Kept) = write(keptFile, json.encodeToString(Kept.serializer(), list).encodeToByteArray())

    /** Written aside, then put in place in one step: a file is there whole, or as it was. */
    private fun write(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, file.name + ".new")
        temporary.writeBytes(bytes)
        if (!temporary.renameTo(file)) throw java.io.IOException("${file.name} could not be put in place")
    }

    /** What an index may name: nothing but the manifest of a port at its own place, with a fingerprint. */
    private fun isSound(entry: IndexEntry) =
        ManifestValidator.ID.matches(entry.id) && ManifestValidator.SHA256.matches(entry.sha256) && entry.path == "ports/${entry.id}/port.json"

    private fun withdrawnBy(ports: List<IndexEntry>, before: Kept?): List<IndexEntry> {
        val listed = ports.map { it.id }.toSet()
        return (before?.ports.orEmpty() + before?.withdrawn.orEmpty()).filter { isSound(it) && it.id !in listed }.distinctBy { it.id }
    }

    private fun pictures(port: PortManifest) = listOfNotNull(port.media.cover, port.media.icon, port.media.hero)

    /** A picture the app does not carry is shown from the place the catalog is published at. Its fingerprint is in the address, so a new picture is not hidden by the old one kept. */
    private fun shown(port: PortManifest): PortManifest {
        fun MediaFile.placed() = if (path to sha256 in ownPictures) this
        else runCatching { copy(url = "${HttpCatalogTransport.BASE}/$PUBLISHED/${URI(null, null, path, null).rawPath}?v=${sha256.take(12)}") }.getOrDefault(this)
        return port.copy(media = port.media.copy(cover = port.media.cover?.placed(), icon = port.media.icon?.placed(), hero = port.media.hero?.placed()))
    }

    /**
     * Looks for a newer list where the catalog is published: its index, only if it changed, then the manifests that are not on the device. Without [force] nobody is asked
     * more than twice a day. The list in use changes only once everything the new one names is there. Whatever was received, this ends with an answer and never throws.
     */
    suspend fun refresh(force: Boolean = false): PortListRefresh = withContext(Dispatchers.IO) {
        load()
        refreshing.withLock {
            val before = kept ?: return@withLock PortListRefresh.Failed(PortListRefresh.Reason.NOT_SAVED)
            val time = now()
            if (!force) {
                if (!incomplete && time - before.checkedAt in 0 until EVERY_MS) return@withLock PortListRefresh.NotDue
                if (failedAt != 0L && time - failedAt in 0 until RETRY_AFTER_MS) return@withLock PortListRefresh.NotDue
            }
            val result = try {
                fetch(before, time)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                log("the list that was received could not be used: $e")
                PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST)
            }
            result.also {
                failedAt = if (result is PortListRefresh.Failed) time else 0L
                log("the list of ports: $result")
            }
        }
    }

    private suspend fun fetch(before: Kept, time: Long): PortListRefresh {
        val answer = when (val answer = transport.get("$PUBLISHED/$INDEX", before.etag.takeIf { !incomplete })) {
            CatalogAnswer.NotModified -> {
                runCatching { save(before.copy(checkedAt = time)) }
                kept = before.copy(checkedAt = time)
                return PortListRefresh.UpToDate(load().ports.size)
            }
            is CatalogAnswer.Body -> answer
            CatalogAnswer.TooLarge -> return PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST)
            CatalogAnswer.Missing, CatalogAnswer.Unavailable -> return PortListRefresh.Failed(PortListRefresh.Reason.NO_ANSWER)
        }
        val index = CatalogLoader.index(answer.text) ?: return PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST)
        val (sound, unsound) = index.ports.distinctBy { it.id }.partition(::isSound)
        unsound.forEach { log("port ${it.id}: its entry in the index is not valid, left out") }
        if (sound.isEmpty()) return PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST)

        val gate = Semaphore(AT_ONCE)
        val got = coroutineScope {
            sound.filter { bytesOf(it) == null }.map { entry ->
                async {
                    gate.withPermit {
                        entry.id to when (val file = transport.get("$PUBLISHED/${entry.path}", null)) {
                            is CatalogAnswer.Body -> file.text.encodeToByteArray().let { bytes ->
                                if (bytes.size > CatalogLoader.MAX_MANIFEST_BYTES || CatalogLoader.sha256(bytes) != entry.sha256.lowercase()) Got.WRONG
                                else if (runCatching { store(entry, bytes) }.isSuccess) Got.KEPT else Got.NOT_SAVED
                            }
                            CatalogAnswer.Unavailable -> Got.NO_ANSWER
                            CatalogAnswer.Missing, CatalogAnswer.TooLarge, CatalogAnswer.NotModified -> Got.WRONG
                        }
                    }
                }
            }.awaitAll().toMap()
        }
        if (Got.NO_ANSWER in got.values) return PortListRefresh.Failed(PortListRefresh.Reason.NO_ANSWER)
        if (Got.NOT_SAVED in got.values) return PortListRefresh.Failed(PortListRefresh.Reason.NOT_SAVED)

        val old = before.ports.associateBy { it.id }
        // A file that is not the one the index names (the index can be published a moment before it), or that this version of the app cannot use: the port stays as it was,
        // and one that was not there waits.
        val ports = sound.mapNotNull { entry ->
            val problem = if (got[entry.id] == Got.WRONG) "its file is not the one of the index" else (CatalogLoader.read(entry, bytesOf(entry)) as? CatalogLoader.Read.Refused)?.reason
            if (problem == null) {
                // An app can carry a correction the catalog does not have yet: it stays as long as the catalog has the very version it corrects.
                val own = ownCopy.byId[entry.id]?.takeIf { entry.sha256.lowercase() in replaced[entry.id].orEmpty() && isSound(it) } ?: return@mapNotNull entry
                log("port ${entry.id}: the version of the catalog is the one the app carries a correction of")
                return@mapNotNull own.copy(sizes = entry.sizes)
            }
            val previous = old[entry.id]?.takeIf { CatalogLoader.read(it, bytesOf(it)) is CatalogLoader.Read.Port }
            log("port ${entry.id}: $problem" + if (previous != null) ", kept as it was" else ", left out")
            previous?.copy(sizes = entry.sizes) ?: entry.takeIf { got[entry.id] != Got.WRONG }
        }
        if (ports.none { CatalogLoader.read(it, bytesOf(it)) is CatalogLoader.Read.Port }) return PortListRefresh.Failed(PortListRefresh.Reason.NOT_A_LIST)
        val whole = Got.WRONG !in got.values
        // Not whole: the index is asked for again in full, sooner.
        val list = Kept(ports, withdrawnBy(ports, before), before.carried, checkedAt = if (whole) time else time - EVERY_MS + RETRY_AFTER_MS, etag = answer.etag.takeIf { whole })
        return lock.withLock {
            if (runCatching {
                    // The ports the app carried may never have been written: they are, before the list names them as withdrawn.
                    (list.ports + list.withdrawn).forEach { entry -> if (!fileOf(entry).isFile) bytesOf(entry)?.let { store(entry, it) } }
                    save(list)
                }.isFailure
            ) return@withLock PortListRefresh.Failed(PortListRefresh.Reason.NOT_SAVED)
            kept = list
            val load = read(list)
            if (load != current.value) current.value = load
            tidy(list)
            // A size that changed is no change of the list.
            if (before.ports.map { it.copy(sizes = emptyMap()) }.toSet() == ports.map { it.copy(sizes = emptyMap()) }.toSet()) PortListRefresh.UpToDate(load.ports.size)
            else PortListRefresh.Updated(load.ports.size, added = ports.count { it.id !in old }, removed = ports.map { it.id }.toSet().let { ids -> old.keys.count { it !in ids } })
        }
    }

    private enum class Got { KEPT, WRONG, NO_ANSWER, NOT_SAVED }

    /** Removes the files no list names any more. */
    private fun tidy(list: Kept) {
        val named = (list.ports + list.withdrawn).map { fileOf(it).name }.toSet()
        manifests.listFiles().orEmpty().filter { it.name !in named }.forEach { it.delete() }
    }

    private companion object {
        const val TAG = "GPPortCatalog"

        /** Where the copy the app carries is, in its assets. */
        const val CARRIED = "catalog"

        /** Where the ports are in the catalog repository. */
        const val PUBLISHED = "v1/vr-ports"
        const val INDEX = "index.json"

        /** Only in the copy the app carries. */
        const val REPLACED = "replaced.json"
        const val EVERY_MS = 12 * 60 * 60 * 1000L
        const val RETRY_AFTER_MS = 10 * 60 * 1000L
        const val AT_ONCE = 6
    }
}
