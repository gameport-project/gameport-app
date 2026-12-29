package app.gameport.core.sync

import app.gameport.core.model.OfficialClientOff
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuoStateTest {
    @Test
    fun `the client is on only when it could be told that nothing turns it off`() {
        assertTrue(duoState(Result.success(null)).on)
        assertFalse(duoState(Result.success(OfficialClientOff.PAUSED)).on)
        assertFalse(duoState(Result.failure(IllegalStateException())).on)
        assertFalse(duoState(null).on)
    }
}
