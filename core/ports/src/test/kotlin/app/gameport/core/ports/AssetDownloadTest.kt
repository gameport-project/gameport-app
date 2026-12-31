package app.gameport.core.ports

import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssetDownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val content = ByteArray(300_001) { (it * 31 % 251).toByte() }
    private val asked: MutableList<String?> = Collections.synchronizedList(mutableListOf())

    /** A server answering from [content]; [parts] tells what it does when asked for a part, the whole file when it says nothing. */
    private fun download(target: File = folder.newFile(), parts: (from: Int, to: Int) -> Pair<Int, ByteArray>?): Pair<String, File> {
        val server = Interceptor { chain ->
            val range = chain.request().header("Range")
            asked += range
            val wanted = range?.removePrefix("bytes=")?.split("-")?.map { it.toInt() }
            val answer = wanted?.let { (from, to) -> parts(from, to) }
            val builder = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("")
            if (wanted != null && answer != null) {
                builder.code(answer.first).body(answer.second.toResponseBody())
                if (answer.first == 206) builder.header("Content-Range", "bytes ${wanted[0]}-${wanted[1]}/${content.size}")
            } else {
                builder.code(200).body(content.toResponseBody())
            }
            builder.build()
        }
        val client = OkHttpClient.Builder().addInterceptor(server).build()
        val sha = runBlocking { AssetDownload(client, splitFrom = 1000, pauseMs = 0).fetch("https://example.test/app.apk", target, content.size.toLong()) { _, _ -> } }
        return sha to target
    }

    private fun expected() = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }

    private fun slice(from: Int, to: Int) = 206 to content.copyOfRange(from, to + 1)

    private fun assertWholeFile(result: Pair<String, File>) {
        assertEquals(expected(), result.first)
        assertArrayEquals(content, result.second.readBytes())
    }

    @Test
    fun `the parts are put together in order`() {
        assertWholeFile(download(parts = ::slice))
        assertEquals(5, asked.size)
    }

    @Test
    fun `a server that gives no parts is read in one go`() {
        assertWholeFile(download { _, _ -> null })
        assertEquals(listOf("bytes=0-0", null), asked)
    }

    @Test
    fun `a part that is refused leaves the file to one connection`() {
        assertWholeFile(download { from, to -> if (from > 0) 503 to ByteArray(0) else slice(from, to) })
    }

    @Test
    fun `a part cut short leaves the file to one connection`() {
        assertWholeFile(download { from, to -> if (from > 0) 206 to content.copyOfRange(from, to) else slice(from, to) })
    }

    @Test
    fun `a part cut once goes on from where it was`() {
        val cut = AtomicBoolean()
        assertWholeFile(download { from, to -> if (from > 0 && cut.compareAndSet(false, true)) 206 to content.copyOfRange(from, from + 100) else slice(from, to) })
        assertEquals(6, asked.size)
        assertFalse(null in asked)
        val starts = asked.drop(1).map { it!!.removePrefix("bytes=").substringBefore('-').toInt() }
        assertEquals("one part asks again, 100 bytes further", 1, starts.count { it - 100 in starts })
    }

    @Test
    fun `a part that only times out is not asked again`() {
        assertWholeFile(download { from, to -> if (from > 0) throw SocketTimeoutException() else slice(from, to) })
        val starts = asked.filterNotNull().drop(1).map { it.substringBefore('-') }
        assertEquals(starts.distinct(), starts)
    }

    @Test
    fun `a storage that refuses the file is not downloaded to again`() {
        val nowhere = File(folder.root, "missing/app.apk")
        assertThrows(IOException::class.java) { download(nowhere, ::slice) }
        assertFalse(null in asked)
    }
}
