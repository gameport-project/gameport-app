package app.gameport.core.ports

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageAccessRetryTest {
    @Test
    fun onlyTheInstallsStoppedForWantOfTheAccessStartAgain() {
        val states = mapOf(
            "a" to PortInstallState.Failed(PortError.NEEDS_STORAGE_ACCESS),
            "b" to PortInstallState.Failed(PortError.DOWNLOAD),
            "c" to PortInstallState.PlacingData,
        )
        assertEquals(listOf("a"), PortInstaller.stoppedForAccess(states))
    }
}
