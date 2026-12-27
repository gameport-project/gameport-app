package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreDisguiseTest {
    private val untouched = GameSettings()
    private val on = GameSettings(picoDisguise = WorkaroundMode.ON, packageName = PackageNameMode.ON)
    private val off = GameSettings(picoDisguise = WorkaroundMode.OFF)
    private val ownName = GameSettings(packageName = PackageNameMode.OFF)
    private val ours = RenamedPackages.nameFor(APP)

    private fun atInstall(settings: GameSettings = untouched, always: Boolean = true, available: Boolean = true, there: Boolean = false, isVr: Boolean? = true) =
        StoreDisguise.givenAtInstall(available, always, settings, there, isVr)

    private fun inForce(settings: GameSettings = untouched, given: Boolean = false, installedAs: String? = GAME, available: Boolean = true) =
        StoreDisguise.inForce(available, given, settings, installedAs)

    @Test
    fun `with the general setting off a new game gets nothing and only the choice of the game counts`() {
        listOf(untouched, on, off, ownName).forEach { assertFalse(atInstall(it, always = false)) }
        assertFalse(inForce())
        assertFalse(inForce(installedAs = null))
        // Under a name of GamePort's own already (every game of a Pico): still nothing.
        assertFalse(inForce(installedAs = ours))
        assertTrue(inForce(on))
        assertFalse(inForce(off))
    }

    @Test
    fun `with the general setting on a new game is disguised`() {
        assertTrue(atInstall())
        // Not known to be VR or flat is taken for VR, as on the page of the game.
        assertTrue(atInstall(isVr = null))
        assertTrue(inForce(given = true, installedAs = null))
    }

    @Test
    fun `an installed game never moves by itself`() {
        assertFalse(atInstall(there = true))
        assertFalse(inForce())
        // Even if something was written down for it: its copy still has its own name.
        assertFalse(inForce(given = true, installedAs = GAME))
    }

    @Test
    fun `a no for the game wins over the general setting`() {
        assertFalse(atInstall(off))
        assertFalse(atInstall(ownName))
        assertFalse(inForce(off, given = true, installedAs = ours))
        assertFalse(inForce(ownName, given = true, installedAs = ours))
    }

    @Test
    fun `a yes for the game holds whatever the general setting is`() {
        assertTrue(inForce(on, given = false, installedAs = GAME))
        assertTrue(inForce(on, given = true, installedAs = ours))
        assertTrue(atInstall(on))
    }

    @Test
    fun `a game installed disguised stays so at its patches and updates once the setting is off`() {
        // The general setting is not even asked: what was given to the game is what counts.
        assertTrue(inForce(given = true, installedAs = ours))
        assertFalse(atInstall(always = false, there = true))
    }

    @Test
    fun `nothing is given on a device without the disguise`() {
        assertFalse(atInstall(available = false))
        assertFalse(inForce(on, available = false))
        assertFalse(inForce(given = true, installedAs = ours, available = false))
    }

    @Test
    fun `a flat game is left out`() {
        assertFalse(atInstall(isVr = false))
        assertFalse(StoreDisguise.movable(available = true, settings = untouched, worn = false, patched = true, isVr = false))
    }

    @Test
    fun `the games offered to be moved leave out the disguised ones and the ones with a no`() {
        fun movable(settings: GameSettings = untouched, worn: Boolean = false, patched: Boolean = true, available: Boolean = true) =
            StoreDisguise.movable(available, settings, worn, patched, isVr = true)
        assertTrue(movable())
        // Chosen for the game but not on its copy yet.
        assertTrue(movable(on))
        assertFalse(movable(worn = true))
        assertFalse(movable(off))
        assertFalse(movable(ownName))
        assertFalse(movable(patched = false))
        assertFalse(movable(available = false))
    }

    @Test
    fun `stored settings read as before and a no is told from no choice`() {
        // A yes, and nothing: the only two things older versions wrote.
        assertEquals(WorkaroundMode.ON, StoreDisguise.choiceOf(true))
        assertEquals(WorkaroundMode.AUTO, StoreDisguise.choiceOf(null))
        assertEquals(WorkaroundMode.OFF, StoreDisguise.choiceOf(false))
        assertNull(StoreDisguise.storedOf(WorkaroundMode.AUTO))
        WorkaroundMode.entries.forEach { assertEquals(it, StoreDisguise.choiceOf(StoreDisguise.storedOf(it))) }
    }

    private companion object {
        const val APP = 804530
        const val GAME = "com.studio.game"
    }

    @Test
    fun `a move that is given up leaves nothing that would start it again`() {
        val asked = GameSettings(packageName = PackageNameMode.ON, picoDisguise = WorkaroundMode.ON)
        val left = StoreDisguise.leftAsItIs(asked, renamed = false, worn = false)
        assertEquals(PackageNameMode.AUTO, left.packageName)
        assertEquals(WorkaroundMode.AUTO, left.picoDisguise)
        // The way back to the game's own name, given up: it keeps the one of GamePort.
        assertEquals(PackageNameMode.ON, StoreDisguise.leftAsItIs(GameSettings(packageName = PackageNameMode.OFF), renamed = true, worn = true).packageName)
        // A copy that wears the disguise under its own name keeps it, and is not moved.
        val worn = StoreDisguise.leftAsItIs(asked, renamed = false, worn = true)
        assertEquals(WorkaroundMode.ON, worn.picoDisguise)
        assertEquals(PackageNameMode.OFF, worn.packageName)
        // A no stays a no.
        assertEquals(WorkaroundMode.OFF, StoreDisguise.leftAsItIs(asked.copy(picoDisguise = WorkaroundMode.OFF), renamed = false, worn = false).picoDisguise)
    }
}
