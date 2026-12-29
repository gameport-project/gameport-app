package app.gameport.core.catalog

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the place the catalog is published at answers to a request for one of its files. */
sealed interface CatalogAnswer {
    /** The file is the one already held (the answer to a conditional request). */
    data object NotModified : CatalogAnswer

    /** The file, with the tag that names this version of it. */
    data class Body(val text: String, val etag: String?) : CatalogAnswer

    /** There is no such file at that place. */
    data object Missing : CatalogAnswer

    /** The file is larger than any the catalog has: it was not read to the end. */
    data object TooLarge : CatalogAnswer

    /** No answer worth keeping: no network, an error. */
    data object Unavailable : CatalogAnswer
}

fun interface CatalogTransport {
    /** Asks for [path], and for the file only if it is no longer the version named by [etag]. */
    suspend fun get(path: String, etag: String?): CatalogAnswer
}

/** [maxBytes]: no file is read beyond that. */
class HttpCatalogTransport(private val base: String = BASE, private val maxBytes: Int = 16 * 1024 * 1024, private val log: (String) -> Unit = { android.util.Log.i("GPCatalog", it) }) : CatalogTransport {
    override suspend fun get(path: String, etag: String?): CatalogAnswer = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = URL("$base/$path").openConnection() as HttpURLConnection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // Said by GamePort: what Android puts there by itself names the device.
            connection.setRequestProperty("User-Agent", "GamePort")
            if (etag != null) connection.setRequestProperty("If-None-Match", etag)
            val code = connection.responseCode
            log("$path: $code")
            when (code) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.use { read(it, connection.contentLengthLong) }?.let { CatalogAnswer.Body(it, connection.getHeaderField("ETag")) } ?: CatalogAnswer.TooLarge.also { log("$path: more than $maxBytes bytes") }
                HttpURLConnection.HTTP_NOT_MODIFIED -> CatalogAnswer.NotModified
                HttpURLConnection.HTTP_NOT_FOUND -> CatalogAnswer.Missing
                else -> CatalogAnswer.Unavailable
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Whatever the network layer throws, some of it is not an IOException: no answer.
            log("$path: ${e.javaClass.simpleName} ${e.message}")
            CatalogAnswer.Unavailable
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * The text of the file, or null when it goes beyond [maxBytes], whatever length was announced. A file shorter than its [announced] length was cut on the way, which is no
     * answer: Android says so by itself, Java only since a recent version. The length is -1 when it is not known (Android unpacks the file, or none was sent): a cut in the
     * packed file or in its pieces is an error there too, and what is left, a file sent without anything to tell its end, is for the readers of the lists to refuse.
     */
    private fun read(input: java.io.InputStream, announced: Long): String? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) {
                if (announced >= 0 && out.size() < announced) throw java.io.EOFException("cut after ${out.size()} bytes of $announced")
                return out.toString("UTF-8")
            }
            if (out.size() + count > maxBytes) return null
            out.write(buffer, 0, count)
        }
    }

    companion object {
        private const val TIMEOUT_MS = 10_000

        /** Where the catalog repository publishes its files. The only place that names it: changing where they are served from is a change of this line. */
        const val BASE = "https://raw.githubusercontent.com/gameport-project/gameport-catalog/main"
    }
}
