package app.gameport.core.sync

import app.gameport.core.model.Answer
import app.gameport.core.model.RunChoices
import app.gameport.core.model.Verdict
import app.gameport.core.model.VoteContext
import app.gameport.core.model.VoteMessage
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerdictSenderTest {
    private val voter = "0123456789abcdef0123456789abcdef"
    private fun message(appId: Int, verdict: Verdict) = VoteMessage(appId, verdict, "0.7.2", "quest", voter)
    private fun message(answer: Answer) = message(answer.appId, answer.verdict).copy(offline = answer.offline)

    @Test
    fun `every answer is sent in order and each one is told it got through`() = runBlocking {
        val sent = mutableListOf<String>()
        val told = mutableListOf<Answer>()
        sendAnswers(listOf(Answer(1, Verdict.WORKS, true), Answer(2, Verdict.FAILS, false)), ::message, { sent += it; Delivery.SENT }) { told += it }
        assertEquals(2, sent.size)
        assertTrue(sent[0].contains("\"appId\":1") && sent[0].contains("\"verdict\":\"works\"") && sent[0].contains("\"offline\":true"))
        assertTrue(sent[1].contains("\"appId\":2") && sent[1].contains("\"verdict\":\"fails\"") && !sent[1].contains("offline"))
        assertEquals(listOf(Answer(1, Verdict.WORKS, true), Answer(2, Verdict.FAILS, false)), told)
    }

    @Test
    fun `the state of the report goes with the answer that carries one`() = runBlocking {
        val sent = mutableListOf<String>()
        val withReport: (Answer) -> VoteMessage = { answer -> message(answer).copy(report = answer.report) }
        sendAnswers(listOf(Answer(1, Verdict.FAILS, false, report = "waiting"), Answer(2, Verdict.FAILS, false)), withReport, { sent += it; Delivery.SENT }) { }
        assertTrue(sent[0].contains("\"report\":\"waiting\""))
        assertFalse(sent[1].contains("report"))
    }

    @Test
    fun `what became of a report is told to the relay in its own words`() {
        assertEquals("sent", ReportStatus.SENT.state())
        assertEquals("waiting", ReportStatus.WAITING.state())
        assertEquals("refused", ReportStatus.REFUSED.state())
        assertEquals("none", ReportStatus.UNAVAILABLE.state())
        // Sending is off: the answer does not go either, so there is nothing to tell.
        assertEquals(null, ReportStatus.OFF.state())
    }

    @Test
    fun `it stops at the first answer that does not get through and tells nothing about the others`() = runBlocking {
        val told = mutableListOf<Int>()
        var calls = 0
        val three = listOf(Answer(1, Verdict.WORKS, false), Answer(2, Verdict.FAILS, false), Answer(3, Verdict.WORKS, false))
        sendAnswers(three, ::message, { calls++; if (calls == 1) Delivery.SENT else Delivery.LATER }) { told += it.appId }
        assertEquals(2, calls)
        assertEquals(listOf(1), told)
    }

    @Test
    fun `nothing waiting sends nothing`() = runBlocking {
        var calls = 0
        sendAnswers(emptyList(), ::message, { calls++; Delivery.SENT }) { }
        assertEquals(0, calls)
    }

    private val sender = VoteMessage(0, Verdict.WORKS, "0.11.2", "quest", voter, context = VoteContext(android = "14", sdk = 34, systemBuild = "v81", ramMb = 5632))
    private val run = RunChoices(
        7, "a.game", 10, 1_000, refreshRate = 90, cpuLevel = 3, app = "0.11.1", gameBuild = "1.0", patch = 15012, patchUpToDate = true, android = "12", sdk = 32, systemBuild = "v72",
        freeMb = 2048, ramMb = 5632, framePlugin = true,
    )

    @Test
    fun `an answer that goes late says what its run was started with, not what the device and GamePort are when it goes`() {
        val sent = voteOf(Answer(7, Verdict.WORKS, false, run = run, runSeconds = 312), sender, "0.11.2").toJson()
        for (said in listOf("\"app\":\"0.11.1\"", "\"game\":\"1.0\"", "\"hz\":90", "\"cpu\":3", "\"pat\":15012", "\"osb\":\"v72\"", "\"run\":312", "\"free\":2048", "\"framePlugin\":true")) assertTrue("$said in $sent", said in sent)
        assertFalse(sent.contains("\"gpu\""))
    }

    @Test
    fun `an answer says which of Steam's online functions its own run used, as known when it goes`() {
        val answer = Answer(7, Verdict.WORKS, false, run = run)
        fun said(now: RunChoices?, of: Answer = answer) = voteOf(of, sender, "0.11.2", now).steamOnline
        assertEquals(emptySet<String>(), said(run))
        assertFalse(voteOf(answer, sender, "0.11.2", run).toJson().contains("steamOnline"))
        // The calls came after the answer: the record of the run knows them when it goes.
        assertEquals(setOf("lobby"), said(run.copy(steamOnline = setOf("lobby"))))
        // Another run, or another process that was given the same number later: never its calls.
        assertEquals(emptySet<String>(), said(run.copy(pid = 11, steamOnline = setOf("lobby"))))
        assertEquals(emptySet<String>(), said(run.copy(at = 2_000, steamOnline = setOf("lobby"))))
        // The record is gone: what was known at the answer.
        assertEquals(setOf("p2p"), said(null, answer.copy(run = run.copy(steamOnline = setOf("p2p")))))
        // The run of the answer is not known: nothing.
        assertEquals(emptySet<String>(), said(run.copy(steamOnline = setOf("lobby")), answer.copy(run = null)))
    }

    @Test
    fun `an answer whose run is not known says nothing of its settings and versions`() {
        val sent = voteOf(Answer(7, Verdict.WORKS, false), sender, "0.10.0").toJson()
        for (key in listOf("game", "hz", "cpu", "gpu", "pat", "cur", "free", "run", "framePlugin")) assertFalse("$key in $sent", sent.contains("\"$key\":"))
        assertTrue(sent.contains("\"osb\":\"v81\"") && sent.contains("\"app\":\"0.10.0\""))
    }

    @Test
    fun `a report says what the last run was started with, or that it is not known`() {
        assertTrue(runFacts(null).contains("not known"))
        val said = runFacts(run.copy(sizePercent = 200, sizeWidth = 3664, sizeHeight = 3840, changed = setOf(RunChoices.SHARPENING)))
        assertTrue(said, said.contains("chosen 200% (3664x3840)") && said.contains("refreshRate=90") && said.contains("changed during the run: sharpening"))
    }

    @Test
    fun `a report says what came of the Steam client, not only that it was chosen`() {
        fun said(chosen: Boolean, outcome: String = "") = runFacts(run.copy(officialClient = chosen, officialClientOutcome = outcome)).substringAfter("steamLobbiesByOfficialClient=").substringBefore(" steamFramePlugin")
        assertEquals("off", said(false))
        assertEquals("on (ready)", said(true, RunChoices.CLIENT_READY))
        assertTrue(said(true, RunChoices.CLIENT_NEEDS_PATCH).startsWith("off (the game was patched before"))
        assertEquals("off (asked for, but not used: no_session)", said(true, "no_session"))
        assertEquals("off (turned off for this game)", runFacts(run.copy(officialClientOff = "turned off for this game")).substringAfter("steamLobbiesByOfficialClient=").substringBefore(" steamFramePlugin"))
        assertTrue(said(true).startsWith("asked for"))
    }

    private var server: HttpServer? = null

    @After
    fun stop() {
        server?.stop(0)
    }

    private fun serve(status: Int, seen: MutableList<Triple<String, String?, String>>): String {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/vote") { exchange ->
            seen += Triple(exchange.requestMethod, exchange.requestHeaders.getFirst("Content-Type"), exchange.requestBody.readBytes().decodeToString())
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
        http.start()
        server = http
        return "http://127.0.0.1:${http.address.port}/vote"
    }

    @Test
    fun `the relay answering 204 is a message that got through, sent as json by POST`() = runBlocking {
        val seen = mutableListOf<Triple<String, String?, String>>()
        val transport = HttpVoteTransport(serve(204, seen))
        assertEquals(Delivery.SENT, transport.post(message(1, Verdict.WORKS).toJson()))
        assertEquals(1, seen.size)
        assertEquals("POST", seen[0].first)
        assertEquals("application/json", seen[0].second)
        assertEquals(message(1, Verdict.WORKS).toJson(), seen[0].third)
    }

    @Test
    fun `any other answer from the relay is not a message that got through`() = runBlocking {
        for (status in listOf(200, 429, 500, 502)) {
            val transport = HttpVoteTransport(serve(status, mutableListOf()))
            assertEquals("status $status", Delivery.LATER, transport.post(message(1, Verdict.WORKS).toJson()))
            server?.stop(0)
        }
    }

    @Test
    fun `an answer the relay refuses is given up, so it cannot block the ones after it`() = runBlocking {
        for (status in listOf(400, 413)) {
            assertEquals("status $status", Delivery.REFUSED, HttpVoteTransport(serve(status, mutableListOf())).post(message(1, Verdict.WORKS).toJson()))
            server?.stop(0)
        }
        val told = mutableListOf<Int>()
        var calls = 0
        sendAnswers(listOf(Answer(1, Verdict.WORKS, false), Answer(2, Verdict.FAILS, false)), ::message, { calls++; if (calls == 1) Delivery.REFUSED else Delivery.SENT }) { told += it.appId }
        assertEquals(listOf(1, 2), told)
    }

    @Test
    fun `a relay that cannot be reached is a message that did not get through, not a crash`() = runBlocking {
        val seen = mutableListOf<Triple<String, String?, String>>()
        val address = serve(204, seen)
        server?.stop(0)
        assertEquals(Delivery.LATER, HttpVoteTransport(address).post(message(1, Verdict.WORKS).toJson()))
    }

    @Test
    fun `a debug build sends to the test route and a release build to the real one`() {
        assertTrue(HttpVoteTransport.addressFor(debuggable = true).endsWith("/test/vote"))
        assertTrue(HttpVoteTransport.addressFor(debuggable = false).endsWith("/vote"))
        assertFalse(HttpVoteTransport.addressFor(debuggable = false).contains("/test/"))
        assertEquals("https://gameport-relay.gameport.workers.dev/vote", HttpVoteTransport.RELAY_VOTE_URL)
    }
}
