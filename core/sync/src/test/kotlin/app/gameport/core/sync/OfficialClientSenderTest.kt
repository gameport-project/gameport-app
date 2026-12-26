package app.gameport.core.sync

import app.gameport.core.model.OfficialClientEvent
import app.gameport.core.model.OfficialClientMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialClientSenderTest {
    private val voter = "0123456789abcdef0123456789abcdef"
    private val events = listOf(OfficialClientEvent(1, "refused", 5, "a", 0), OfficialClientEvent(2, "no_answer", 0, "a", 0))
    private fun message(event: OfficialClientEvent) = OfficialClientMessage(event, "0.9.9", "quest", "Quest 3", "eureka", OfficialClientSender.onceFor(voter, event.build, "2026-12-26"))

    @Test
    fun `what does not get through waits, and what the relay refuses is given up`() = runBlocking {
        val done = mutableListOf<OfficialClientEvent>()
        sendOfficialClientEvents(events, ::message, { Delivery.LATER }) { done += it }
        assertTrue(done.isEmpty())
        val sent = mutableListOf<String>()
        sendOfficialClientEvents(events, ::message, { sent += it; if (sent.size == 1) Delivery.REFUSED else Delivery.SENT }) { done += it }
        assertEquals(events, done)
        assertFalse(sent.any { voter in it })
    }

    @Test
    fun `the number of a device holds for one build and one day only`() {
        val once = OfficialClientSender.onceFor(voter, "a", "2026-12-26")
        assertTrue(Regex("[0-9a-f]{32}").matches(once))
        assertEquals(once, OfficialClientSender.onceFor(voter, "a", "2026-12-26"))
        assertNotEquals(once, OfficialClientSender.onceFor(voter, "a", "2026-12-27"))
        assertNotEquals(once, OfficialClientSender.onceFor(voter, "b", "2026-12-26"))
        assertNotEquals(once, voter)
    }

    @Test
    fun `a debug build has its own route`() {
        assertTrue(OfficialClientSender.addressFor(true).endsWith("/test/official-client"))
        assertTrue(OfficialClientSender.addressFor(false).endsWith("workers.dev/official-client"))
    }
}
