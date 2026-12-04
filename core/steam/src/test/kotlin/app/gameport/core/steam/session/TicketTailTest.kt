package app.gameport.core.steam.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TicketTailTest {
    @Test
    fun `a ticket keeps the account in the game for 3 minutes when the time counts on Steam`() {
        assertEquals(3 * 60 * 1_000L, ticketTailMs(countsPlaytimeOnSteam = true))
    }

    @Test
    fun `with the counting turned off a ticket keeps the account in the game only as long as a service needs`() {
        assertEquals(PLAYING_TICKET_ONLY_MS, ticketTailMs(countsPlaytimeOnSteam = false))
        // Long enough for a service to check a ticket made a moment ago, far shorter than the minute Steam counts in.
        assertTrue(ticketTailMs(false) in 10_000L..60_000L)
    }
}
