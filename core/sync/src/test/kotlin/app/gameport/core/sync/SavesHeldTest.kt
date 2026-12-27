package app.gameport.core.sync

import app.gameport.core.model.SavesProof
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavesHeldTest {
    private fun proof(local: Map<String, String>, cloud: Map<String, String>, agreed: Map<String, String>? = null, uncovered: Int = 0) = savesProof(local, cloud, agreed, uncovered)

    @Test
    fun `the same files on both sides are held`() = assertEquals(SavesProof.HELD, proof(mapOf("a" to "1"), mapOf("a" to "1", "b" to "2")))

    @Test
    fun `no save seen in the copy is no proof, whatever Steam has`() {
        assertEquals(SavesProof.NONE_SEEN, proof(emptyMap(), emptyMap()))
        // Another account's saves are in a folder this account's rules do not name.
        assertEquals(SavesProof.NONE_SEEN, proof(emptyMap(), mapOf("a" to "1"), agreed = mapOf("a" to "1")))
    }

    @Test
    fun `files of Steam no rule covers leave a doubt on the ones of the device`() = assertEquals(SavesProof.NOT_HELD, proof(mapOf("a" to "1"), mapOf("a" to "1"), uncovered = 1))

    @Test
    fun `a cloud that lists nothing any more is no proof for saves agreed on before`() =
        assertEquals(SavesProof.NOT_HELD, proof(mapOf("a" to "1"), emptyMap(), agreed = mapOf("a" to "1")))

    @Test
    fun `one file Steam no longer has is enough`() =
        assertEquals(SavesProof.NOT_HELD, proof(mapOf("a" to "1", "b" to "2"), mapOf("a" to "1"), agreed = mapOf("a" to "1", "b" to "2")))

    @Test
    fun `a save Steam had and has a newer one of is held, one changed here is not`() {
        assertEquals(SavesProof.HELD, proof(mapOf("a" to "1"), mapOf("a" to "9"), agreed = mapOf("a" to "1")))
        assertEquals(SavesProof.NOT_HELD, proof(mapOf("a" to "2"), mapOf("a" to "9"), agreed = mapOf("a" to "1")))
        assertEquals(SavesProof.NOT_HELD, proof(mapOf("a" to "1"), mapOf("a" to "9")))
    }

    @Test
    fun `a waiting choice of Steam's saves is never a proof`() = assertEquals(SavesProof.NOT_HELD, savesProof(mapOf("a" to "1"), mapOf("a" to "1"), null, 0, steamChosen = true))

    private suspend fun ask(proof: SavesProof?, answers: Boolean = true, online: Boolean = true): Pair<SavesProof, Int> {
        var asked = 0
        return askForProof({ online }, { asked++; answers }, { proof }) to asked
    }

    @Test
    fun `only what the look came to is a proof, never the word of the game`() = runTest {
        SavesProof.entries.forEach { assertEquals(it to 1, ask(it)) }
        assertEquals(SavesProof.NOT_LOOKED to 1, ask(null))
        assertEquals(SavesProof.NO_ANSWER to 1, ask(null, answers = false))
    }

    @Test
    fun `nothing is asked without a connection`() = runTest { assertEquals(SavesProof.OFFLINE to 0, ask(SavesProof.HELD, online = false)) }

    @Test
    fun `a copy that said it is open is taken for open a while`() {
        val answers = OpenAnswers()
        answers.answered("a", open = true, now = 1_000)
        assertTrue(answers.isOpen("a", 60_000))
        assertFalse(answers.isOpen("a", 200_000))
        answers.answered("a", open = false, now = 61_000)
        assertFalse(answers.isOpen("a", 62_000))
    }

    @Test
    fun `a copy no record knows is on screen until it leaves or stops speaking`() {
        val copies = UnrecordedCopies()
        copies.seen("a", 1_000)
        assertTrue(copies.isOnScreen("a", 60_000))
        assertFalse(copies.isOnScreen("a", 100_000))
        copies.seen("a", 100_000)
        copies.left("a")
        assertFalse(copies.isOnScreen("a", 100_001))
    }
}
