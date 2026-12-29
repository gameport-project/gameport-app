package app.gameport.core.sync

import android.content.Context
import app.gameport.core.catalog.CatalogAnswer
import app.gameport.core.catalog.CatalogTransport
import app.gameport.core.catalog.HttpCatalogTransport
import app.gameport.core.model.AndroidCatalog
import app.gameport.core.model.Withdrawal
import app.gameport.core.model.visibleTo
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How long the network is left alone after it gave no answer. */
private const val RETRY_AFTER_MS = 10 * 60 * 1000L

/**
 * A file of the catalog repository kept on the device: asked again when it is old, with a conditional request so a file that did not change costs
 * next to nothing, and replaced only by an answer that [accepts] says is what it should be.
 */
internal class KeptFile(
    private val folder: File,
    private val name: String,
    private val path: String,
    private val transport: CatalogTransport,
    private val now: () -> Long,
    private val maxAgeMs: Long,
) {
    private val file = File(folder, name)
    private val etagFile = File(folder, "$name.etag")

    /** When the network last gave no answer: it is not asked again for a few minutes, so a screen that opens again and again does not call again and again. */
    @Volatile private var failedAt = 0L

    fun read(): String? = runCatching { file.readText() }.getOrNull()

    /** The text of the new file when an answer replaced the one kept; null when nothing changed (still fresh, not modified, no answer, or an answer refused). */
    suspend fun refreshIfStale(accepts: (String) -> Boolean): String? {
        if (file.exists() && now() - file.lastModified() < maxAgeMs) return null
        if (failedAt != 0L && now() - failedAt < RETRY_AFTER_MS) return null
        when (val answer = transport.get(path, etag = etagFile.takeIf { file.exists() && it.exists() }?.readText())) {
            CatalogAnswer.NotModified -> file.setLastModified(now())
            CatalogAnswer.Unavailable, CatalogAnswer.Missing, CatalogAnswer.TooLarge -> failedAt = now()
            is CatalogAnswer.Body -> {
                if (!accepts(answer.text)) return null
                val temporary = File(folder, "$name.tmp")
                runCatching {
                    temporary.writeText(answer.text)
                    temporary.renameTo(file)
                    file.setLastModified(now())
                    answer.etag?.let(etagFile::writeText) ?: etagFile.delete()
                }
                return answer.text
            }
        }
        return null
    }
}

/**
 * The Steam apps that have an Android build, read from the catalog repository. What was last read is kept on the device and asked again when it is a few
 * hours old. The catalog shipped with GamePort is what shows until the first answer, and when none ever comes. An answer that is not a catalog never
 * replaces the one kept.
 */
@Singleton
class AndroidCatalogRepository internal constructor(
    folder: File,
    private val snapshot: () -> String?,
    transport: CatalogTransport,
    /** Whether adult apps may be shown (see AgePolicy): when it is false they are left out of what this repository gives, whoever asks. */
    private val canSeeAdult: kotlinx.coroutines.flow.StateFlow<Boolean> = MutableStateFlow(true),
    private val adult: app.gameport.core.settings.AdultApps? = null,
    now: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(@ApplicationContext context: Context, age: app.gameport.core.settings.AgeStore, adult: app.gameport.core.settings.AdultApps) : this(
        folder = context.filesDir,
        snapshot = { runCatching { context.assets.open(SNAPSHOT).bufferedReader().use { it.readText() } }.getOrNull() },
        transport = HttpCatalogTransport(),
        canSeeAdult = age.canSeeAdult,
        adult = adult,
    )

    private val kept = KeptFile(folder, "android-catalog.json", "v1/catalog.json", transport, now, REFRESH_MS)
    private val lock = Mutex()
    private val catalog = MutableStateFlow(AndroidCatalog.parse(kept.read()) ?: AndroidCatalog.parse(snapshot()))

    init {
        learnAdult(catalog.value)
    }

    private fun learnAdult(read: AndroidCatalog?) {
        read?.let { adult?.learn(it.apps.filter { app -> app.isAdult }.map { app -> app.appid }) }
    }

    /** The catalog, or null if neither a kept copy nor the shipped one can be read. */
    fun observe(): Flow<AndroidCatalog?> = kotlinx.coroutines.flow.combine(catalog, canSeeAdult) { kept, ok -> kept?.visibleTo(ok) }

    val current: AndroidCatalog? get() = catalog.value?.visibleTo(canSeeAdult.value)

    /** Every app the catalogue lists, adult ones included (what the scan of the account reads first is not what the screens show), or null when there is no catalogue. */
    fun knownAppIds(): Set<Int>? = catalog.value?.apps?.mapTo(HashSet()) { it.appid }?.takeIf { it.isNotEmpty() }

    /** What the catalog saw withdrawn of the app, or null: a game installed before then stays installed, and Steam may stop answering for it. Adult apps count too. */
    fun withdrawalOf(appId: Int): Withdrawal? = catalog.value?.of(appId)?.withdrawal

    /** The apps that had an Android version and are withdrawn for now, adult ones included. */
    fun withdrawnIds(): Set<Int> = catalog.value?.apps.orEmpty().filter { it.withdrawal != null && it.android == "ready" }.mapTo(HashSet()) { it.appid }

    /** The apps with an Android build that can be installed now, as the screens may show them (the age rules apply), with their names; null when there is no catalogue. */
    fun installableApps(): Map<Int, String>? = current?.apps?.filter { it.installable }?.associate { it.appid to it.name }?.takeIf { it.isNotEmpty() }

    /** Every app with an Android build that can be installed now, adult ones included: what the alerts compare with, so a change of the age rules makes no app look new. Null when there is no catalogue. */
    fun installableIds(): Set<Int>? = catalog.value?.apps?.filter { it.installable }?.mapTo(HashSet()) { it.appid }?.takeIf { it.isNotEmpty() }

    /** Asks for a newer file when the one kept is old. Safe to call whenever a screen that needs the catalog opens. */
    suspend fun refreshIfStale() {
        lock.withLock {
            kept.refreshIfStale { AndroidCatalog.parse(it) != null }?.let { catalog.value = AndroidCatalog.parse(it); learnAdult(catalog.value) }
        }
    }

    private companion object {
        const val SNAPSHOT = "android-catalog/catalog.json"
        const val REFRESH_MS = 3 * 60 * 60 * 1000L
    }
}
