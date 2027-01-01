package app.gameport.core.ports

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response

/**
 * Downloads a release file over several connections, each taking a part of it: a server gives more to four than to one. A file that is small, a server
 * that gives no parts, or parts that keep failing, are left to a single connection.
 * A part that is cut off goes on from where it was, after a moment.
 */
internal class AssetDownload(client: OkHttpClient, private val splitFrom: Long = SPLIT_FROM, private val tellEveryMs: Long = 500, private val pauseMs: Long = PAUSE_MS) {
    // Over HTTP/2 the parts would share one connection, which is what they are there to avoid.
    private val client = client.newBuilder().protocols(listOf(Protocol.HTTP_1_1)).build()

    /**
     * Writes [url] to [target] and returns its SHA-256. [size] is what the release says the file weighs. [onProgress] is told how much has come, and the
     * whole size (0 when nothing tells it).
     */
    suspend fun fetch(url: String, target: File, size: Long, onProgress: (received: Long, total: Long) -> Unit): String = withContext(Dispatchers.IO) {
        if (size >= splitFrom) {
            try {
                val total = sizeInParts(url)
                if (total != null && total >= splitFrom) {
                    inParts(url, target, total, onProgress)
                    return@withContext sha256(target)
                }
            } catch (e: DiskException) {
                // Downloading again would only fill the storage again.
                throw e
            } catch (e: IOException) {
                // One connection is still to be tried: what stops it too is what gets told.
                ensureActive()
            }
        }
        whole(url, target, size, onProgress)
    }

    private fun request(url: String, range: String? = null): Response {
        val request = Request.Builder().url(url).header("User-Agent", "GamePort")
        if (range != null) request.header("Range", "bytes=$range")
        return client.newCall(request.build()).execute()
    }

    /** The size of the file, when its server gives parts of it. */
    private fun sizeInParts(url: String): Long? = request(url, "0-0").use { response ->
        if (response.code != 206) return null
        response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
    }

    private suspend fun inParts(url: String, target: File, total: Long, onProgress: (Long, Long) -> Unit) = coroutineScope {
        onDisk { RandomAccessFile(target, "rw").use { it.setLength(0) } }
        val received = AtomicLong()
        val ticker = launch {
            while (true) {
                delay(tellEveryMs)
                onProgress(received.get(), total)
            }
        }
        (0 until PARTS).map { index ->
            async(Dispatchers.IO) { part(url, target, total * index / PARTS, total * (index + 1) / PARTS - 1, total, received) }
        }.awaitAll()
        ticker.cancelAndJoin()
    }

    private suspend fun CoroutineScope.part(url: String, target: File, from: Long, to: Long, total: Long, received: AtomicLong) {
        onDisk { RandomAccessFile(target, "rw") }.use { output ->
            var next = from
            var tries = 0
            while (next <= to) {
                val start = next
                try {
                    request(url, "$next-$to").use { response ->
                        // The same bytes of the same file, or the parts would not fit together.
                        if (response.code != 206 || response.header("Content-Range") != "bytes $next-$to/$total") throw IOException("part refused: HTTP ${response.code}")
                        val body = response.body ?: throw IOException("empty answer")
                        onDisk { output.seek(next) }
                        body.byteStream().use { input ->
                            read(input) { buffer, count ->
                                if (count > to - next + 1) throw IOException("part too long")
                                onDisk { output.write(buffer, 0, count) }
                                next += count
                                received.addAndGet(count.toLong())
                            }
                        }
                        if (next <= to) throw IOException("part cut short")
                    }
                } catch (e: DiskException) {
                    throw e
                } catch (e: IOException) {
                    ensureActive()
                    // A try that waited for nothing until it timed out is not made again: one connection is tried instead.
                    if (++tries >= TRIES || (e is InterruptedIOException && next == start)) throw e
                    // Longer each time, for a network that is away for a few seconds to be back.
                    delay(pauseMs * tries)
                }
            }
        }
    }

    /** What the storage refused, told apart from what the network did: the cause keeps why. */
    private class DiskException(cause: IOException) : IOException(cause.message, cause)

    private inline fun <T> onDisk(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw DiskException(e)
    }

    private fun CoroutineScope.whole(url: String, target: File, size: Long, onProgress: (Long, Long) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        request(url).use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("empty answer")
            val total = body.contentLength().takeIf { it > 0 } ?: size
            var received = 0L
            var lastTell = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    read(input) { buffer, count ->
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        received += count
                        val now = System.currentTimeMillis()
                        if (now - lastTell >= tellEveryMs) {
                            lastTell = now
                            onProgress(received, total)
                        }
                    }
                }
            }
        }
        return digest.hex()
    }

    private fun CoroutineScope.sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> read(input) { buffer, count -> digest.update(buffer, 0, count) } }
        return digest.hex()
    }

    private inline fun CoroutineScope.read(input: InputStream, take: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(BUFFER)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return
            take(buffer, count)
            ensureActive()
        }
    }

    private fun MessageDigest.hex(): String = digest().joinToString("") { "%02x".format(it) }

    private companion object {
        const val PARTS = 4
        const val TRIES = 3
        const val PAUSE_MS = 2_000L
        const val SPLIT_FROM = 16L * 1024 * 1024
        const val BUFFER = 64 * 1024
    }
}
