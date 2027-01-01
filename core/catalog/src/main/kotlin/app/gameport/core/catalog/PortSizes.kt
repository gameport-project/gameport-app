package app.gameport.core.catalog

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** `v1/vr-ports/sizes.json` of the catalog: the size in bytes of the app of each port, by the asset pattern of its manifest. */
@Serializable
internal data class SizesFile(val schemaVersion: Int = 0, val sizes: Map<String, Map<String, Long>> = emptyMap())

/**
 * How much the app of each port weighs, as the catalog publishes it, so no device asks the projects themselves. The file is kept on the device and asked for twice a day
 * at most; without it, or for a port it does not name, there is no size.
 */
@Singleton
class PortSizes internal constructor(
    private val kept: File,
    private val transport: CatalogTransport,
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        kept = File(context.filesDir, "port-catalog/sizes.json"),
        transport = HttpCatalogTransport(maxBytes = CatalogLoader.MAX_INDEX_BYTES),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var askedAt: Long? = null

    /** The size of the file [pattern] names for the port [id], or null. */
    suspend fun appSize(id: String, pattern: String): Long? = withContext(Dispatchers.IO) {
        lock.withLock {
            refresh()
            runCatching { parse(kept.readText())?.sizes?.get(id)?.get(pattern) }.getOrNull()?.takeIf { it > 0 }
        }
    }

    private suspend fun refresh() {
        val time = now()
        if (kept.isFile && time - kept.lastModified() in 0 until EVERY_MS) return
        if (askedAt?.let { time - it in 0 until RETRY_AFTER_MS } == true) return
        askedAt = time
        val answer = runCatching { transport.get(PATH, null) }.getOrNull() as? CatalogAnswer.Body ?: return
        if (parse(answer.text) == null) return
        runCatching {
            kept.parentFile?.mkdirs()
            kept.writeText(answer.text)
            kept.setLastModified(time)
        }
    }

    private fun parse(text: String) = runCatching { json.decodeFromString(SizesFile.serializer(), text) }.getOrNull()?.takeIf { it.schemaVersion == SCHEMA_VERSION }

    private companion object {
        const val PATH = "v1/vr-ports/sizes.json"
        const val SCHEMA_VERSION = 1
        const val EVERY_MS = 12 * 60 * 60 * 1000L
        const val RETRY_AFTER_MS = 10 * 60 * 1000L
    }
}
