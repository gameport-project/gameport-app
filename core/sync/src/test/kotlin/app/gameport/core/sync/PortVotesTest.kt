package app.gameport.core.sync

import app.gameport.core.model.PortVote
import app.gameport.core.model.PortVoteMessage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PortVotesTest {
    private val unsent = mapOf("a-port" to PortVote(true, "1", sent = false), "b-port" to PortVote(false, null, sent = false), "c-port" to PortVote(true, null, sent = false))
    private val message = { port: String, vote: PortVote -> PortVoteMessage(port, vote.works, vote.version, "0.9.5", "quest", "0".repeat(32)) }

    private fun sentWith(vararg answers: Delivery): List<String> {
        val left = answers.toMutableList()
        val done = mutableListOf<String>()
        runTest { sendPortVotes(unsent, message, { left.removeAt(0) }, { port, _ -> done += port }) }
        return done
    }

    @Test
    fun `a refused answer is given up, and the next ones go`() {
        assertEquals(listOf("a-port", "b-port", "c-port"), sentWith(Delivery.SENT, Delivery.REFUSED, Delivery.SENT))
    }

    @Test
    fun `without the relay the answers wait`() {
        assertEquals(listOf("a-port"), sentWith(Delivery.SENT, Delivery.LATER))
    }

    @Test
    fun `the test builds use the test routes`() {
        assertEquals("https://gameport-relay.gameport.workers.dev/test/port-vote", PortRoutes.vote(true))
        assertEquals("https://gameport-relay.gameport.workers.dev/ports/jkxr", PortRoutes.reports(false, "jkxr"))
    }
}
