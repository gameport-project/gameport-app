package app.gameport.core.catalog

import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HttpCatalogTransportTest {
    /** Answers one request with [answer] as it is, then hangs up. */
    private fun asked(answer: String, maxBytes: Int = 100): CatalogAnswer = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
        val serving = thread {
            server.accept().use { socket ->
                val lines = socket.getInputStream().bufferedReader()
                do { val line = lines.readLine() } while (!line.isNullOrEmpty())
                runCatching { socket.getOutputStream().apply { write(answer.toByteArray()); flush() } }
            }
        }
        runBlocking { HttpCatalogTransport("http://127.0.0.1:${server.localPort}", maxBytes, log = {}).get("index.json", null) }.also { serving.join(5_000) }
    }

    private fun ok(body: String, length: Int? = body.length) = "HTTP/1.1 200 OK\r\nETag: \"v1\"\r\nConnection: close\r\n" + (length?.let { "Content-Length: $it\r\n" } ?: "") + "\r\n" + body

    @Test
    fun `a file is read with its tag, up to the size allowed`() {
        assertEquals(CatalogAnswer.Body("é".repeat(3), "\"v1\""), asked(ok("é".repeat(3), 6)))
        assertEquals(CatalogAnswer.Body("x".repeat(100), "\"v1\""), asked(ok("x".repeat(100))))
    }

    @Test
    fun `a file larger than allowed is not kept, whether its size was announced or not`() {
        assertEquals(CatalogAnswer.TooLarge, asked(ok("x".repeat(101))))
        assertEquals(CatalogAnswer.TooLarge, asked(ok("x".repeat(50_000), length = null)))
    }

    @Test
    fun `a file that was cut, no file, or no sense at all, is not a file`() {
        assertEquals(CatalogAnswer.Unavailable, asked(ok("half", length = 80)))
        assertEquals("one byte missing", CatalogAnswer.Unavailable, asked(ok("x".repeat(99), length = 100)))
        val pieces = "HTTP/1.1 200 OK\r\nConnection: close\r\nTransfer-Encoding: chunked\r\n\r\n"
        assertEquals(CatalogAnswer.Body("half", null), asked("${pieces}4\r\nhalf\r\n0\r\n\r\n"))
        assertEquals("cut inside a piece", CatalogAnswer.Unavailable, asked("${pieces}50\r\nhalf"))
        assertEquals("cut between two pieces", CatalogAnswer.Unavailable, asked("${pieces}4\r\nhalf\r\n"))
        assertEquals(CatalogAnswer.Missing, asked("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n"))
        assertEquals(CatalogAnswer.Unavailable, asked("HTTP/1.1 429 Too Many\r\nContent-Length: 0\r\n\r\n"))
        assertEquals(CatalogAnswer.Unavailable, runBlocking { HttpCatalogTransport("http://127.0.0.1:99999999", log = {}).get("index.json", null) })
        assertEquals("not a web address", CatalogAnswer.Unavailable, runBlocking { HttpCatalogTransport("file:///nowhere", log = {}).get("index.json", null) })
    }
}
