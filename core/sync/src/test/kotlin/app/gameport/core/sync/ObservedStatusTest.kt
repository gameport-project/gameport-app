package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class ObservedStatusTest {
    private val same = mapOf("a" to "1")
    private val other = mapOf("a" to "2")

    @Test
    fun `saves that differ from the cloud are to be sent`() {
        assertEquals(SyncStatus.PENDING, statusAfterObserving(SyncStatus.OK, other, same))
        assertEquals(SyncStatus.PENDING, statusAfterObserving(null, other, same))
    }

    @Test
    fun `a new save the cloud does not have is to be sent`() {
        assertEquals(SyncStatus.PENDING, statusAfterObserving(SyncStatus.OK, mapOf("a" to "1", "b" to "1"), same))
    }

    @Test
    fun `saves that agree end what was to be sent`() {
        assertEquals(SyncStatus.OK, statusAfterObserving(SyncStatus.PENDING, same, same))
        assertEquals(SyncStatus.OK, statusAfterObserving(SyncStatus.WAITING, same, same))
        assertEquals(null, statusAfterObserving(SyncStatus.OK, same, same))
    }

    @Test
    fun `a sync that did not go through is not hidden by looking at the saves`() {
        assertEquals(null, statusAfterObserving(SyncStatus.OFFLINE, other, same))
        assertEquals(null, statusAfterObserving(SyncStatus.FAILED, other, same))
        assertEquals(null, statusAfterObserving(SyncStatus.OFFLINE, same, same))
        assertEquals(null, statusAfterObserving(SyncStatus.WAITING, other, same))
    }

    private val summary = SideSummary(1, 1, 1)
    private val conflict = SyncAction.Conflict(summary, summary)
    private val download = SyncAction.Download(emptyList(), emptyList())

    @Test
    fun `a comparison only settles what is settled`() {
        assertEquals(SyncStatus.OK, statusAfterPlan(SyncAction.None, launch = true, last = true, cloudChosen = false))
        assertEquals("the Android saves are still to be looked at", null, statusAfterPlan(SyncAction.None, launch = true, last = false, cloudChosen = false))
        assertEquals(null, statusAfterPlan(SyncAction.Upload(emptyList(), emptyList()), launch = false, last = true, cloudChosen = false))
        assertEquals(null, statusAfterPlan(download, launch = true, last = true, cloudChosen = false))
        assertEquals(SyncStatus.WAITING, statusAfterPlan(conflict, launch = false, last = true, cloudChosen = false))
    }

    @Test
    fun `newer saves on Steam leave nothing to send, unless they were chosen over the ones here`() {
        assertEquals(SyncStatus.OK, statusAfterPlan(download, launch = false, last = true, cloudChosen = false))
        assertEquals(SyncStatus.WAITING, statusAfterPlan(download, launch = false, last = true, cloudChosen = true))
        assertEquals(SyncStatus.WAITING, statusAfterPlan(download, launch = false, last = false, cloudChosen = false))
    }
}
