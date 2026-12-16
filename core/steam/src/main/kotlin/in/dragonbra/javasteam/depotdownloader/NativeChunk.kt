package `in`.dragonbra.javasteam.depotdownloader

import java.util.concurrent.atomic.AtomicLong

/**
 * Downloads, decrypts, decompresses, checks and writes one depot chunk in native code (libsteamchunk.so, built from
 * `steamchunk/` at the root of this repository), so the chunk data never reaches the JVM heap. Chunks that go through a proxy or a LAN cache,
 * and chunks the native path keeps failing on, take the JVM path of the downloader.
 *
 * Adapted from the native chunk path of WinlatorXR's depot downloader (GPLv3).
 */
object NativeChunk {
    const val ERR_NET = -1
    const val ERR_DATA = -2
    const val ERR_FILE = -3
    const val ERR_INTERNAL = -4
    const val ERR_HTTP_BASE = -1000

    /** Failures of one chunk on the native path before that chunk is given to the JVM path. */
    const val MAX_FAILURES = 4

    /** Chunks fetched on each path, for logs. */
    val nativeChunks = AtomicLong()
    val jvmChunks = AtomicLong()

    /** False when the library cannot be loaded: everything then runs on the JVM path, as before. */
    val available: Boolean by lazy {
        try {
            System.loadLibrary("steamchunk")
            true
        } catch (t: Throwable) {
            false
        }
    }

    /** Where the blocking fetches run: threads of their own, so a slow network does not take the ones the rest of the app reads and writes files with. */
    val dispatcher = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(32)

    /** Opens a session for one downloader. Its fetches write nothing once [end] has returned. */
    @JvmStatic
    external fun begin(): Long

    @JvmStatic
    external fun end(session: Long)

    /** HTTP status of a failed [fetch], or 0 when it did not fail on a status. */
    fun httpStatus(result: Int): Int = if (result <= ERR_HTTP_BASE) ERR_HTTP_BASE - result else 0

    /**
     * Fetches [path] from [host]:[port] over HTTP or HTTPS and writes the chunk into [file] at [offset].
     * @return the uncompressed length written, or one of the negative ERR_ codes.
     */
    @JvmStatic
    external fun fetch(
        session: Long,
        host: String,
        port: Int,
        https: Boolean,
        path: String,
        depotKey: ByteArray,
        compressedLength: Int,
        uncompressedLength: Int,
        checksum: Int,
        file: String,
        offset: Long,
    ): Int

    /** The message for the calling thread's last failed [fetch]. */
    @JvmStatic
    external fun lastError(): String?
}
