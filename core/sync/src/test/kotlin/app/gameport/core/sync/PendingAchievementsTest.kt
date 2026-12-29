package app.gameport.core.sync

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PendingAchievementsTest {
    @get:Rule val temp = TemporaryFolder()

    private lateinit var file: File

    @Before
    fun setUp() {
        file = File(temp.root, "pending.json")
    }

    /** Another one on the same file is GamePort started again. */
    private val pending get() = PendingAchievements(file)

    @Test
    fun `what was taken is there when GamePort starts again`() {
        assertTrue(pending.add(7, 10, listOf("A")))
        assertTrue(pending.add(7, 10, listOf("A", "B")))
        assertEquals(listOf(WaitingAchievements(7, 10, listOf("A", "B"))), pending.of(7))
    }

    @Test
    fun `stopped before Steam answered, it is sent again, and only what Steam answered about goes`() {
        pending.add(7, 10, listOf("A"))
        val sent = pending.of(7).single()
        assertEquals(1, pending.of(7).size)
        pending.add(7, 10, listOf("B"))
        pending.settle(sent)
        assertEquals(listOf("B"), pending.of(7).single().names)
        pending.settle(pending.of(7).single())
        assertFalse(file.exists())
    }

    @Test
    fun `what one account unlocked is never sent to another`() {
        pending.add(7, 10, listOf("A"))
        assertEquals(emptyList<WaitingAchievements>(), pending.of(8))
        assertEquals(1, pending.of(7).size)
    }

    @Test
    fun `what an earlier version kept is still sent`() {
        file.writeText("""{"10":["A","B"]}""")
        val kept = pending.of(7).single()
        assertEquals(WaitingAchievements(0, 10, listOf("A", "B")), kept)
        pending.settle(kept)
        assertEquals(emptyList<WaitingAchievements>(), pending.of(7))
    }

    @Test
    fun `what cannot be written is not said to be kept`() {
        assertFalse(PendingAchievements(File(File(temp.root, "file").apply { writeText("") }, "pending.json")).add(7, 10, listOf("A")))
    }

    @Test
    fun `one left from an earlier run is only for the account that played`() {
        assertEquals(7L, ownerOfAchievements(signedIn = 7, game = 7, leftFromEarlierRun = true))
        assertNull(ownerOfAchievements(signedIn = 8, game = 7, leftFromEarlierRun = true))
        assertEquals(8L, ownerOfAchievements(signedIn = 8, game = 7, leftFromEarlierRun = false))
        assertEquals("nobody signed in: it waits for its account", 7L, ownerOfAchievements(signedIn = 0, game = 7, leftFromEarlierRun = true))
    }

    @Test
    fun `an account changed during a send gets nothing more of the other one`() {
        val pending = PendingAchievements(java.io.File.createTempFile("pending", ".json").apply { delete(); deleteOnExit() })
        pending.add(7, 10, listOf("a"))
        pending.add(7, 11, listOf("b"))
        var signedIn = 7L
        val sent = mutableListOf<Int>()
        pending.forEachWaiting({ signedIn }) { sent += it.appId; signedIn = 8L }
        assertEquals(listOf(10), sent)
    }
}
