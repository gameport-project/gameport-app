package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReachedTest {
    @Test
    fun `every answer has its fixed code and reads back`() {
        assertEquals(listOf("never_started", "menu", "in_game", "offline_only", "other"), Reached.entries.map { it.code })
        Reached.entries.forEach { assertEquals(it, Reached.parse(Reached.write(it))) }
    }

    @Test
    fun `an unknown or missing code is no answer`() {
        assertNull(Reached.parse("elsewhere"))
        assertNull(Reached.parse(null))
        assertNull(Reached.write(null))
    }
}
