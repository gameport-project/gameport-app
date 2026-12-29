package app.gameport.feature.downloads

import app.gameport.core.model.InstallStep
import app.gameport.core.ports.PortError
import app.gameport.core.ports.PortInstallState
import app.gameport.feature.downloads.PortAction.ALLOW_FILES
import app.gameport.feature.downloads.PortAction.CANCEL
import app.gameport.feature.downloads.PortAction.DISCARD
import app.gameport.feature.downloads.PortAction.REOPEN_CONFIRMATION
import app.gameport.feature.downloads.PortAction.RETRY
import org.junit.Assert.assertEquals
import org.junit.Test

class PortActionsTest {
    @Test
    fun `an install can be stopped until Android is installing`() {
        assertEquals(listOf(CANCEL), portActions(PortInstallState.Resolving))
        assertEquals(listOf(CANCEL), portActions(PortInstallState.Installing(InstallStep.WAITING_TURN)))
        assertEquals(listOf(REOPEN_CONFIRMATION, CANCEL), portActions(PortInstallState.Installing(InstallStep.AWAITING_CONFIRMATION)))
        assertEquals(emptyList<PortAction>(), portActions(PortInstallState.Installing(InstallStep.WORKING)))
        assertEquals(emptyList<PortAction>(), portActions(PortInstallState.PlacingData))
    }

    @Test
    fun `a failure can be tried again when trying again can change something`() {
        assertEquals(listOf(RETRY, DISCARD), portActions(PortInstallState.Failed(PortError.DOWNLOAD)))
        assertEquals(listOf(ALLOW_FILES, RETRY, DISCARD), portActions(PortInstallState.Failed(PortError.NEEDS_STORAGE_ACCESS)))
        assertEquals(listOf(DISCARD), portActions(PortInstallState.Failed(PortError.NOT_INSTALLABLE)))
    }
}
