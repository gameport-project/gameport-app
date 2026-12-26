package app.gameport.core.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialClientHandTest {
    private val hand = OfficialClientHand()

    @Test
    fun `no ticket is asked for while the official client has the hand, for that game only`() {
        assertTrue(hand.set("a.b", true))
        assertFalse(hand.ticketAllowed("a.b", playsWithout = false))
        assertTrue(hand.ticketAllowed("c.d", playsWithout = false))
    }

    @Test
    fun `tickets work again once the client failed`() {
        hand.set("a.b", true)
        assertTrue(hand.set("a.b", false))
        assertTrue(hand.ticketAllowed("a.b", playsWithout = false))
    }

    @Test
    fun `with the option off nothing changes`() {
        // Every ticket request of a game says who has the hand: "not the client" is no change.
        assertFalse(hand.set("a.b", false))
        assertTrue(hand.ticketAllowed("a.b", playsWithout = false))
        assertFalse(hand.ticketAllowed("a.b", playsWithout = true))
    }

    @Test
    fun `saying the same again is no change`() {
        assertTrue(hand.set("a.b", true))
        assertFalse(hand.set("a.b", true))
        assertTrue(hand.has("a.b"))
    }
}
