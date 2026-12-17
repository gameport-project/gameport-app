package app.gameport.core.install

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/**
 * Patches a game's APK while the rest of the game is still downloading, so the time of the patch is not added to the time of the download.
 *
 * It is only ever a head start. The result is kept aside, in [directory], outside the download: nothing that looks at the download can take it for a
 * finished game. Once the download is complete the caller asks [settle] whether it can be used, then moves it with [moveTo]; in any other case it
 * patches as if this class did not exist.
 */
internal class EarlyPatch<K : Any>(
    private val scope: CoroutineScope,
    private val directory: File,
    /** Everything the patch of this APK is told, read when the patch starts and again when its result is taken. Null when this APK is not one to patch early. */
    private val keyFor: suspend (File) -> K?,
    private val patch: suspend (input: File, output: File, key: K) -> Unit,
) {
    private class Attempt<K>(val source: File, val length: Long, val modified: Long, val result: Deferred<K?>)

    private val output = File(directory, "patched")
    private var attempt: Attempt<K>? = null
    private var closed = false

    @Volatile
    private var usableFor: File? = null

    /** Told of a file the download has finished. The first APK is looked at, anything else is ignored. */
    @Synchronized
    fun offer(file: File) {
        if (closed || attempt != null || !file.extension.equals("apk", ignoreCase = true)) return
        val length = file.length()
        val modified = file.lastModified()
        val result = scope.async(Dispatchers.IO) {
            try {
                val key = keyFor(file) ?: return@async null
                directory.deleteRecursively()
                check(directory.mkdirs())
                patch(file, output, key)
                key
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                directory.deleteRecursively()
                null
            }
        }
        attempt = Attempt(file, length, modified, result)
    }

    /**
     * Waits for the early patch, if there is one, and says whether it is the patch [original] needs. When it is not, what it wrote is removed, so it takes no room
     * from the patch that follows. To be called WITHOUT holding the lock the patches run under: the early patch needs that lock to finish.
     */
    suspend fun settle(original: File?): Boolean {
        val current = synchronized(this) { attempt } ?: return false
        val key = current.result.await()
        val usable = key != null && original != null &&
            current.source.canonicalFile == original.canonicalFile &&
            original.length() == current.length && original.lastModified() == current.modified &&
            runCatching { keyFor(original) }.getOrNull() == key
        if (usable) usableFor = original else directory.deleteRecursively()
        return usable
    }

    /** Moves the patched [original] to [destination], if [settle] said it could be used. Waits for nothing. */
    fun moveTo(original: File, destination: File): Boolean {
        if (usableFor == null || usableFor != original) return false
        usableFor = null
        destination.parentFile?.mkdirs()
        return output.renameTo(destination)
    }

    /** Ends it, whatever happened: waits for a patch still writing, then removes what is left. */
    suspend fun close() {
        val current = synchronized(this) {
            closed = true
            attempt
        }
        current?.result?.let { runCatching { it.cancel(); it.join() } }
        directory.deleteRecursively()
    }
}
