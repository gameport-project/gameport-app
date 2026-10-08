package app.gameport.core.steam

import app.gameport.core.steam.session.SteamSessionHolder
import `in`.dragonbra.javasteam.depotdownloader.IDownloadListener
import `in`.dragonbra.javasteam.depotdownloader.data.AppItem
import `in`.dragonbra.javasteam.depotdownloader.data.DownloadItem
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
class JavaSteamGameDownloader @Inject constructor(
    private val sessions: SteamSessionHolder,
) : GameDownloader {
    override suspend fun download(appId: Int, depotIds: List<Int>, directory: File, depotBytes: Map<Int, Long>, branch: String, onProgress: (Float, Long) -> Unit) {
        withContext(Dispatchers.IO) {
            val session = sessions.current.value ?: error("Not signed in to Steam")
            val startBytes = session.receivedBytes(depotIds)
            directory.mkdirs()
            // Resuming: the downloader must check what is already there, not believe its own notes (see [DownloadState]).
            DownloadState.forgetForResume(directory)
            val failure = AtomicReference<Throwable?>()
            // The downloader reports a failure but does not always finish: waiting for its completion alone would wait for ever.
            val failed = kotlinx.coroutines.CompletableDeferred<Unit>()
            // Each depot reports the fraction of its own download; the overall figure weighs each by its size.
            val fractionByDepot = ConcurrentHashMap<Int, Float>()

            // The speed shown is worked out from what was received over time, so it is told at a steady pace and not only when a chunk completes.
            val latest = java.util.concurrent.atomic.AtomicReference(NO_PROGRESS_YET)
            val ticker = launch {
                while (true) {
                    delay(PROGRESS_TICK_MS)
                    onProgress(latest.get(), session.receivedBytes(depotIds) - startBytes)
                }
            }
            session.newDepotDownloader().use { downloader ->
                downloader.addListener(object : IDownloadListener {
                    override fun onChunkCompleted(
                        depotId: Int,
                        depotPercentComplete: Float,
                        compressedBytes: Long,
                        uncompressedBytes: Long,
                    ) {
                        fractionByDepot[depotId] = depotPercentComplete
                        // What came over the network, so files checked on disk (a resumed download) do not count.
                        val overall = DownloadProgress.overall(depotIds, fractionByDepot, depotBytes)
                        latest.set(overall)
                        onProgress(overall, session.receivedBytes(depotIds) - startBytes)
                    }

                    override fun onDownloadFailed(item: DownloadItem, error: Throwable) {
                        android.util.Log.w("GPDownloader", "download failed", error)
                        failure.set(error)
                        failed.complete(Unit)
                    }
                })
                // Named depots only. Filtering by operating system would also pick up untagged
                // depots, which are the Windows build.
                require(depotIds.isNotEmpty()) { "No Android depot to download." }
                downloader.add(AppItem(appId, installDirectory = directory.absolutePath, branch = branch, depot = depotIds))
                downloader.finishAdding()
                try {
                    kotlinx.coroutines.coroutineScope {
                        val completion = async { downloader.getCompletion().await() }
                        kotlinx.coroutines.selects.select<Unit> {
                            completion.onAwait { }
                            failed.onAwait { completion.cancel() }
                        }
                    }
                } finally {
                    ticker.cancel()
                }
            }
            failure.get()?.let { throw it }
        }
    }
}

/** How often the received bytes are told to the install, whatever the downloader reports. */
private const val PROGRESS_TICK_MS = 1_000L

/** Told before any chunk is complete: the progress is not known yet, and the one the install already shows (a resumed download) stays. */
const val NO_PROGRESS_YET = -1f
