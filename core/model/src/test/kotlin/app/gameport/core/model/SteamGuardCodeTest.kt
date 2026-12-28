package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SteamGuardCodeTest {
    @Test
    fun `the case, the spaces and the dashes do not matter`() {
        for (typed in listOf("K7XQP", "k7xqp", " k7xqp ", "k7 xqp", "K7-xqp", "k7xqp\n")) assertEquals("K7XQP", steamGuardCode(typed))
    }

    @Test
    fun `a longer spare code is not cut`() = assertEquals("K7XQP2R", steamGuardCode("k7xqp2r"))
}
