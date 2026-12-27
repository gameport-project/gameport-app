package app.gameport.core.sync

import app.gameport.core.model.GameFile
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.zip.ZipInputStream
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GameFilesSenderTest {
    private lateinit var server: HttpServer
    private val parts = sortedMapOf<Int, ByteArray>()
    private val calls = mutableListOf<String>()
    private var startBody = ""

    /** What the relay answers to the next calls of parts and of the end, before it takes them. */
    private val failures = ArrayDeque<Int>()
    private var finished = 0
    private val waited = mutableListOf<Long>()
    private lateinit var relay: GameFilesRelay
    private val meta = ReportMeta(3504270, "0.11.1-alpha.39", "quest", "0123456789abcdef0123456789abcdef")
    private val token = "a".repeat(64)

    @Before
    fun open() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/files/") { exchange ->
            val body = exchange.requestBody.readBytes()
            val step = exchange.requestURI.path.substringAfterLast('/')
            calls += "$step?${exchange.requestURI.query}"
            val query = exchange.requestURI.query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
            val failure = failures.removeFirstOrNull()
            if (failure != null) exchange.sendResponseHeaders(failure, -1)
            else if (step == "start") {
                startBody = body.decodeToString()
                val answer = """{"id":7,"token":"$token","partBytes":1000,"maxBytes":50000}""".toByteArray()
                exchange.sendResponseHeaders(200, answer.size.toLong())
                exchange.responseBody.write(answer)
            } else {
                assertEquals(token, exchange.requestHeaders.getFirst("x-gameport-upload"))
                if (step == "part") parts[query.getValue("seq").toInt()] = body else finished = query.getValue("parts").toInt()
                exchange.sendResponseHeaders(204, -1)
            }
            exchange.close()
        }
        server.start()
        relay = GameFilesRelay("http://127.0.0.1:${server.address.port}/files", listOf(1, 2, 3)) { waited += it }
    }

    @After
    fun close() = server.stop(0)

    private val bytes = mapOf("lib/arm64-v8a/libUnreal.so" to Random(1).nextBytes(4500), "classes.dex" to Random(2).nextBytes(10))
    private val files = bytes.map { (path, content) -> GameFile(path, content.size.toLong(), content.size.toLong()) }

    private fun sendAll(progress: MutableList<Float> = mutableListOf()) {
        val output = PartsOutput(relay, relay.start(meta, "some player", files))
        writeGameFiles(output, "Game: Some game\n", files, { ByteArrayInputStream(bytes.getValue(it.path)) }) { progress += it }
        output.finish()
    }

    @Test
    fun `the zip goes in parts of the size the relay asks for, and holds the files and their list`() {
        val progress = mutableListOf<Float>()
        sendAll(progress)
        assertTrue(calls.first().contains("appId=3504270&app=0.11.1-alpha.39&device=quest") && calls.first().contains("discord=some"))
        assertEquals("""{"files":[{"name":"lib/arm64-v8a/libUnreal.so","size":4500},{"name":"classes.dex","size":10}]}""", startBody)
        assertEquals((1..finished).toList(), parts.keys.toList())
        assertTrue(finished >= 5 && parts.values.toList().dropLast(1).all { it.size == 1000 } && parts.getValue(finished).size in 1..1000)
        val whole = ByteArrayOutputStream().also { out -> parts.values.forEach(out::write) }.toByteArray()
        val read = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(whole)).use { zip -> while (true) { val entry = zip.nextEntry ?: break; read[entry.name] = zip.readBytes() } }
        assertEquals(setOf("files/lib/arm64-v8a/libUnreal.so", "files/classes.dex", "files.txt"), read.keys)
        bytes.forEach { (path, content) -> assertArrayEquals(content, read["files/$path"]) }
        assertTrue(read.getValue("files.txt").decodeToString().let { it.startsWith("Game: Some game") && "libUnreal.so  4500  " in it })
        assertEquals(1f, progress.last())
    }

    @Test
    fun `a part the relay could not take is sent again, without starting over`() {
        val upload = relay.start(meta, "x", files)
        failures += listOf(500, 429)
        relay.part(upload, 1, ByteArray(1000) { 5 }, 1000)
        assertEquals(listOf(1L, 2L), waited)
        assertArrayEquals(ByteArray(1000) { 5 }, parts[1])
        assertEquals(4, calls.size)
    }

    @Test
    fun `it stops at once when the relay refuses, and after the last wait when it stays away`() {
        val upload = relay.start(meta, "x", files)
        fun resultOf(vararg answers: Int): GameFilesResult {
            failures.clear()
            waited.clear()
            failures += answers.toList()
            return assertThrows(GameFilesRefused::class.java) { relay.part(upload, 1, ByteArray(1), 1) }.result
        }
        assertEquals(GameFilesResult.TOO_LARGE, resultOf(413))
        assertEquals(GameFilesResult.FAILED, resultOf(404))
        assertTrue(waited.isEmpty())
        assertEquals(GameFilesResult.LATER, resultOf(503, 503, 503, 503))
        assertEquals(3, waited.size)
        server.stop(0)
        failures.clear()
        waited.clear()
        assertEquals(GameFilesResult.LATER, assertThrows(GameFilesRefused::class.java) { relay.finish(upload, 1) }.result)
        assertEquals(3, waited.size)
    }

    @Test
    fun `a relay that is full or not ready is told as later, and more than it takes is never sent`() {
        failures += 507
        assertEquals(GameFilesResult.LATER, assertThrows(GameFilesRefused::class.java) { relay.start(meta, "x", files) }.result)
        val output = PartsOutput(relay, GameFilesUpload(7, token, 1000, 1500))
        assertEquals(GameFilesResult.TOO_LARGE, assertThrows(GameFilesRefused::class.java) { output.write(ByteArray(1501)) }.result)
        assertTrue(parts.isEmpty())
    }
}
