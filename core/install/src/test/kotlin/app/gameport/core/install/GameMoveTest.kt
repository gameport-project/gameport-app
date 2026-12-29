package app.gameport.core.install

import app.gameport.core.model.SavesProof
import app.gameport.core.model.SavesQuestion
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameMoveTest {
    /** Writes down what is done, in order. [state] tells how the game is: null when it is closed. */
    private class Fake(var proof: SavesProof, val installs: Boolean = true, val declines: Boolean = false, val state: (Fake) -> State? = { null }) : GameMove.Steps, SavesBeforeRemoval, KeptCopies {
        val done = mutableListOf<String>()
        var question: SavesQuestion? = null
        private var oldThere = true
        val left = LeftCopies(this, this, ask = { _, it -> question = it }, note = { _, _ -> }, isInstalled = { oldThere }, remove = { _, _ -> done += "remove after"; true })
        var disguise = false

        override suspend fun prove(appId: Int, packageName: String) = proof.also { check(appId == 10 && packageName == "a.b"); done += "prove" }
        override fun isOnScreen(packageName: String) = state(this) == State.ON_SCREEN
        override fun isOpen(packageName: String) = state(this) != null
        override suspend fun removeOldFirst() { done += "remove first"; oldThere = declines }
        override suspend fun install(onTurn: () -> Unit): Boolean {
            done += "wait"
            onTurn()
            done += if (disguise) "install disguised" else "install"
            return installs
        }
        override fun keepDisguise(kept: Boolean) = disguise.also { disguise = kept }
        override suspend fun recordNewCopy() { done += "record"; whenRecorded() }
        var whenRecorded: () -> Unit = {}
        override fun get(appId: Int): String? = null
        override fun keep(appId: Int, packageName: String) = Unit
        override fun forget(appId: Int) = Unit

        fun move(unattended: Boolean, accepted: Boolean) = GameMove(this, left, 10, "a.b", unattended, agreedFor = if (accepted) "a.b" else null)
        fun moveAgreedFor(other: String) = GameMove(this, left, 10, "a.b", unattended = false, agreedFor = other)
        suspend fun run(unattended: Boolean, accepted: Boolean) = move(unattended, accepted).run(this)
    }

    private enum class State { PAUSED, ON_SCREEN }

    private val doubts = SavesProof.entries - SavesProof.HELD

    @Test
    fun `nothing is installed or removed while the saves are not proved, one game or several`() = runTest {
        for (proof in doubts) for (unattended in listOf(true, false)) {
            val steps = Fake(proof)
            assertEquals(GameMove.Result.SavesAtRisk(proof), steps.run(unattended = unattended, accepted = false))
            assertEquals(listOf("prove"), steps.done)
            assertFalse(steps.disguise)
        }
    }

    @Test
    fun `one game with its saves on Steam makes room first`() = runTest {
        val steps = Fake(SavesProof.HELD)
        assertEquals(GameMove.Result.Moved, steps.run(unattended = false, accepted = false))
        assertEquals(listOf("prove", "remove first", "wait", "install", "record"), steps.done)
        assertFalse(steps.disguise)
    }

    @Test
    fun `a loss that was agreed to still keeps the old copy until the new one is in`() = runTest {
        for (proof in doubts) {
            val steps = Fake(proof)
            assertEquals(GameMove.Result.Moved, steps.run(unattended = false, accepted = true))
            assertEquals(listOf("prove", "wait", "install", "record", "remove after"), steps.done)
        }
    }

    @Test
    fun `a loss agreed to for another copy says nothing of this one`() = runTest {
        for (proof in doubts) {
            val steps = Fake(proof)
            assertEquals(GameMove.Result.SavesAtRisk(proof), steps.moveAgreedFor("com.gameport.g10").run(steps))
            assertEquals(listOf("prove"), steps.done)
        }
    }

    @Test
    fun `several games keep the old copy until the new one is in, and keep the disguise`() = runTest {
        val steps = Fake(SavesProof.HELD)
        assertEquals(GameMove.Result.Moved, steps.run(unattended = true, accepted = false))
        // The disguise is written before the install: GamePort may be closed right after it.
        assertEquals(listOf("prove", "wait", "install disguised", "record", "prove", "remove after"), steps.done)
        assertTrue(steps.disguise)
    }

    @Test
    fun `the old copy is looked at again before it goes, unless its loss was agreed to`() = runTest {
        // Its saves were on Steam before the install, and are not any more: it was played meanwhile.
        for (unattended in listOf(true, false)) {
            val steps = Fake(SavesProof.HELD, declines = true)
            steps.whenRecorded = { steps.proof = SavesProof.NOT_HELD }
            assertEquals(GameMove.Result.Moved, steps.run(unattended = unattended, accepted = false))
            assertFalse("remove after" in steps.done)
            assertEquals(SavesQuestion(SavesProof.NOT_HELD, oldCopy = true, "a.b"), steps.question)
        }
    }

    @Test
    fun `an install that did not go through keeps the old copy and gives no disguise`() = runTest {
        val steps = Fake(SavesProof.HELD, installs = false)
        assertEquals(GameMove.Result.NotInstalled, steps.run(unattended = true, accepted = false))
        assertEquals(listOf("prove", "wait", "install disguised"), steps.done)
        assertFalse(steps.disguise)
    }

    @Test
    fun `several games leave alone the one that is open, even paused, or that was opened meanwhile`() = runTest {
        for (state in State.entries) {
            val open = Fake(SavesProof.HELD) { state }
            assertEquals(GameMove.Result.Open, open.run(unattended = true, accepted = false))
            assertEquals(emptyList<String>(), open.done)
            // Only known once the copy was asked.
            val said = Fake(SavesProof.HELD) { fake -> state.takeIf { "prove" in fake.done } }
            assertEquals(GameMove.Result.Open, said.run(unattended = true, accepted = false))
            assertEquals(listOf("prove"), said.done)
            val opened = Fake(SavesProof.HELD) { fake -> state.takeIf { "wait" in fake.done } }
            assertEquals(GameMove.Result.Open, opened.run(unattended = true, accepted = false))
            assertEquals(listOf("prove", "wait"), opened.done)
            assertFalse(opened.disguise)
        }
    }

    @Test
    fun `the old copy is not removed first while it is on screen`() = runTest {
        val steps = Fake(SavesProof.HELD) { State.ON_SCREEN }
        steps.run(unattended = false, accepted = false)
        assertFalse("remove first" in steps.done)
    }

    @Test
    fun `the question is known before the patch, and nothing is done for it`() = runTest {
        for (proof in doubts) {
            val steps = Fake(proof)
            assertEquals(GameMove.Result.SavesAtRisk(proof), steps.move(unattended = false, accepted = false).stoppedBy())
            assertEquals(listOf("prove"), steps.done)
        }
        assertNull(Fake(SavesProof.HELD).move(unattended = false, accepted = false).stoppedBy())
    }

    @Test
    fun `the name to come is known before the patch`() {
        assertEquals("g", GameMove.nameToCome("a.b", null, "g", restored = false))
        assertEquals("g", GameMove.nameToCome("g", "a.b", "g", restored = false))
        assertEquals("a.b", GameMove.nameToCome("g", "a.b", null, restored = true))
        assertEquals("g", GameMove.nameToCome("g", "a.b", null, restored = false))
    }

    @Test
    fun `a copy that works stays until the new one is in when the name to come was refused before`() = runTest {
        fun moveOf(steps: Fake) = GameMove(steps, steps.left, 10, "a.b", unattended = false, agreedFor = null, mayBeRefused = true)
        val refused = Fake(SavesProof.HELD, installs = false)
        assertEquals(GameMove.Result.NotInstalled, moveOf(refused).run(refused))
        assertEquals(listOf("prove", "wait", "install"), refused.done)
        val taken = Fake(SavesProof.HELD)
        assertEquals(GameMove.Result.Moved, moveOf(taken).run(taken))
        assertEquals(listOf("prove", "wait", "install", "record", "prove", "remove after"), taken.done)
    }
}
