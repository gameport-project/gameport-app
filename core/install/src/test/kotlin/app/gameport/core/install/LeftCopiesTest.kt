package app.gameport.core.install

import app.gameport.core.install.LeftCopies.Reason
import app.gameport.core.model.SavesProof
import app.gameport.core.model.SavesQuestion
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeftCopiesTest {
    private val stored = HashMap<Int, String>()

    private inner class Device(var proof: SavesProof, var onScreen: Boolean = false, var open: Boolean = false, val removes: Boolean = true) : SavesBeforeRemoval, KeptCopies {
        var asked = 0
        var removals = 0
        var question: SavesQuestion? = null
        var whileAsked: () -> Unit = {}
        var installed = true
        val copies = LeftCopies(this, this, ask = { _, it -> question = it }, note = { _, _ -> }, isInstalled = { installed }, remove = { _, _ -> removals++; removes })

        override suspend fun prove(appId: Int, packageName: String) = proof.also { asked++; whileAsked() }
        override fun isOnScreen(packageName: String) = onScreen
        override fun isOpen(packageName: String) = onScreen || open
        override fun get(appId: Int) = stored[appId]
        override fun keep(appId: Int, packageName: String) { stored[appId] = packageName }
        override fun forget(appId: Int) { stored.remove(appId) }

        suspend fun end(reason: Reason) = copies.end(10, "a.b", reason)
        suspend fun endAnyway() = copies.endAgreed(10, "a.b", agreedFor = "a.b")
    }

    private val doubts = SavesProof.entries - SavesProof.HELD

    @Test
    fun `a copy goes only with its saves on Steam, or with the player's word`() = runTest {
        for (reason in Reason.entries) {
            val held = Device(SavesProof.HELD)
            held.end(reason)
            assertEquals(1 to 1, held.asked to held.removals)
            assertNull(held.question)
            for (doubt in doubts) {
                val device = Device(doubt)
                device.end(reason)
                assertEquals("$reason $doubt", 0, device.removals)
            }
        }
        for (doubt in doubts) Device(doubt).let { it.endAnyway(); assertEquals(1, it.removals) }
    }

    @Test
    fun `asked about one copy, answered when another is the old one`() = runTest {
        for (doubt in doubts) {
            val device = Device(doubt)
            device.copies.end(10, "com.gameport.g10", Reason.PAGE)
            val agreedFor = device.question?.packageName
            assertEquals("com.gameport.g10", agreedFor)
            // The two copies changed places meanwhile: this one was never asked about.
            device.copies.endAgreed(10, "a.b", agreedFor)
            assertEquals(2 to 0, device.asked to device.removals)
            assertEquals(SavesQuestion(doubt, oldCopy = true, "a.b"), device.question)
            device.copies.endAgreed(10, "a.b", device.question?.packageName)
            assertEquals(1, device.removals)
        }
    }

    @Test
    fun `a copy in use never goes, even with the player's word or opened while it was asked`() = runTest {
        for (reason in Reason.entries) {
            val playing = Device(SavesProof.HELD, onScreen = true)
            playing.end(reason)
            playing.endAnyway()
            assertEquals(0 to 0, playing.asked to playing.removals)
            val opened = Device(SavesProof.HELD)
            opened.whileAsked = { opened.onScreen = true }
            opened.end(reason)
            assertEquals(0, opened.removals)
        }
    }

    @Test
    fun `GamePort does not close a paused copy by itself`() = runTest {
        for (reason in listOf(Reason.FRONT, Reason.PAGE)) Device(SavesProof.HELD, open = true).let { it.end(reason); assertEquals(0 to 0, it.asked to it.removals) }
        // The player asked for it.
        Device(SavesProof.HELD, open = true).let { it.end(Reason.PLAYER); assertEquals(1, it.removals) }
    }

    @Test
    fun `a copy is not started again while its question waits`() = runTest {
        val device = Device(SavesProof.NOT_HELD)
        device.end(Reason.PAGE)
        device.end(Reason.PAGE)
        device.end(Reason.FRONT)
        assertEquals(1, device.asked)
        assertEquals(SavesQuestion(SavesProof.NOT_HELD, oldCopy = true, "a.b"), device.question)
        device.end(Reason.PLAYER)
        assertEquals(2, device.asked)
    }

    @Test
    fun `a copy left as it is is not asked about again, even after GamePort was closed, until the player asks`() = runTest {
        val device = Device(SavesProof.NOT_HELD)
        device.end(Reason.PAGE)
        device.copies.leave(10, "a.b")
        assertNull(device.question)
        val later = Device(SavesProof.HELD)
        later.end(Reason.FRONT)
        later.end(Reason.PAGE)
        assertEquals(0, later.asked)
        later.end(Reason.PLAYER)
        assertEquals(1, later.removals)
        assertTrue(stored.isEmpty())
    }

    @Test
    fun `a copy that is gone is not asked about`() = runTest {
        val device = Device(SavesProof.NO_ANSWER).apply { installed = false }
        device.end(Reason.PLAYER)
        assertEquals(0, device.asked)
        assertNull(device.question)
    }

    @Test
    fun `a new move forgets the answer about an earlier copy`() = runTest {
        val device = Device(SavesProof.HELD)
        device.copies.leave(10, "a.b")
        device.copies.forget(10)
        device.end(Reason.PAGE)
        assertEquals(1, device.removals)
    }

    @Test
    fun `without a connection the question comes on the page only, and the copy is looked at again later`() = runTest {
        val device = Device(SavesProof.OFFLINE)
        device.end(Reason.FRONT)
        assertNull(device.question)
        device.end(Reason.PAGE)
        assertEquals(SavesProof.OFFLINE, device.question?.proof)
        device.proof = SavesProof.HELD
        device.end(Reason.FRONT)
        assertEquals(1, device.removals)
    }

    @Test
    fun `a removal that was declined is tried again from the page, not each time GamePort comes back`() = runTest {
        val device = Device(SavesProof.HELD, removes = false)
        device.end(Reason.PLAYER)
        device.end(Reason.FRONT)
        assertEquals(1, device.removals)
        device.end(Reason.PAGE)
        assertEquals(2, device.removals)
    }

    @Test
    fun `the copy left behind is found both ways, and never the one of another game`() {
        val ours = "com.gameport.g10"
        assertEquals("a.b", LeftCopies.leftBehind(10, ours, "a.b", ours, keepsOwnName = false, recorded = mapOf(10 to ours)))
        // A demo that shares the package is recorded under it.
        assertNull(LeftCopies.leftBehind(10, ours, "a.b", ours, keepsOwnName = false, recorded = mapOf(10 to ours, 11 to "a.b")))
        assertEquals(ours, LeftCopies.leftBehind(10, "a.b", null, ours, keepsOwnName = true, recorded = mapOf(10 to "a.b")))
        assertNull(LeftCopies.leftBehind(10, "a.b", null, ours, keepsOwnName = false, recorded = mapOf(10 to "a.b")))
    }
}
