package app.gameport.core.install

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageRepairTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun retries(failed: Boolean = true, alreadyRetried: Boolean = false, installed: Boolean = true, busy: Boolean = false, writable: Boolean = true) =
        StorageRepair.retries(failed, alreadyRetried, installed, busy) { writable }

    @Test
    fun `a failed install goes on once its folder can be written`() {
        assertTrue(retries())
        assertFalse(retries(writable = false))
    }

    @Test
    fun `nothing is retried twice, nor a game that is gone, busy or not failed`() {
        assertFalse(retries(alreadyRetried = true))
        assertFalse(retries(installed = false))
        assertFalse(retries(busy = true))
        assertFalse(retries(failed = false))
    }

    @Test
    fun `files that waited for the game are moved to its folder under their names`() {
        val staged = File(folder.newFolder("staged"), "assets/a.bin").apply { parentFile!!.mkdirs(); writeText("abc") }
        val target = File(folder.root, "obb/pkg")
        val problems = mutableListOf<String>()

        val placed = ExpansionFiles.placeStaged(listOf("assets/a.bin" to staged), target, problems)

        assertEquals(listOf("assets/a.bin"), placed)
        assertEquals("abc", File(target, "assets/a.bin").readText())
        assertFalse(staged.exists())
        assertTrue(problems.isEmpty())
    }
}
