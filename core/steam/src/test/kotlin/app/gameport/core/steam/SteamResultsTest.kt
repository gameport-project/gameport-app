package app.gameport.core.steam

import app.gameport.core.model.SteamResults
import `in`.dragonbra.javasteam.enums.EResult
import org.junit.Assert.assertEquals
import org.junit.Test

class SteamResultsTest {
    @Test
    fun `the numbers are those of Steam's results`() {
        assertEquals(setOf(EResult.NoConnection, EResult.Busy, EResult.Timeout, EResult.ServiceUnavailable, EResult.TryAnotherCM).map { it.code() }.toSet(), SteamResults.TRANSIENT)
        assertEquals(setOf(EResult.LoggedInElsewhere, EResult.LogonSessionReplaced, EResult.AlreadyLoggedInElsewhere).map { it.code() }.toSet(), SteamResults.SESSION_TAKEN)
    }
}
