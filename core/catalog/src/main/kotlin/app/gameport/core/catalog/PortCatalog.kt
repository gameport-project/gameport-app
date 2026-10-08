package app.gameport.core.catalog

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The catalog of ports, for now the one the app carries (assets/catalog). It is read once and kept. Getting it from the network, with the
 * same index and the same checks, is to come: only where the bytes come from will change.
 */
@Singleton
class PortCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val lock = Mutex()
    private var loaded: CatalogLoad? = null

    suspend fun load(): CatalogLoad = lock.withLock {
        loaded ?: withContext(Dispatchers.IO) {
            val index = runCatching { context.assets.open("$ROOT/index.json").use { it.readBytes().decodeToString() } }
                .getOrElse { return@withContext CatalogLoad(emptyList(), listOf(SkippedPort("*", "the catalog is missing: ${it.message}"))) }
            CatalogLoader.load(index) { path -> runCatching { context.assets.open("$ROOT/$path").use { it.readBytes() } }.getOrNull() }
        }.also { loaded = it }
    }

    private companion object {
        const val ROOT = "catalog"
    }
}
