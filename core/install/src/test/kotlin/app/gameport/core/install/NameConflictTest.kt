package app.gameport.core.install

import app.gameport.core.model.InstallError
import app.gameport.core.model.InstallError.CopyOutOfSight.Way
import app.gameport.core.model.PackageNameMode
import app.gameport.core.model.RenamedPackages
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NameConflictTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** The case of the reports: the uninstall went through, nothing is in sight, and the name is still refused. */
    private val held = NameConflict.Facts("com.example.game", PackageNameMode.AUTO, recordedHere = false, seen = false, known = false, apkOnly = false)

    @Test
    fun `a name held out of sight is given up for GamePort's own`() {
        assertTrue(NameConflict.mayRename(held))
        assertTrue(NameConflict.mayRename(held.copy(mode = PackageNameMode.ON)))
    }

    @Test
    fun `the choice to keep the game's own name is respected`() = assertFalse(NameConflict.mayRename(held.copy(mode = PackageNameMode.OFF)))

    @Test
    fun `a game that may hold saves on this account is never renamed`() {
        assertFalse(NameConflict.mayRename(held.copy(recordedHere = true)))
        assertFalse(NameConflict.mayRename(held.copy(seen = true)))
        assertFalse(NameConflict.mayRename(held.copy(known = true)))
        assertFalse(NameConflict.mayRename(held.copy(apkOnly = true)))
    }

    @Test
    fun `a game refused under GamePort's own name is not renamed again`() {
        for (mode in PackageNameMode.entries) assertFalse(NameConflict.mayRename(held.copy(refused = RenamedPackages.nameFor(10), mode = mode)))
    }

    @Test
    fun `a refused way back leaves the game under GamePort's name`() {
        assertTrue(NameConflict.staysRenamed(current = "com.gameport.g10", refused = "com.example.game"))
        assertFalse(NameConflict.staysRenamed(current = "com.example.game", refused = "com.gameport.g10"))
    }

    @Test
    fun `an install left refused goes on by itself, once`() {
        assertTrue(NameConflict.goesOnByItself(held, failed = true, retried = false, lastFailure = "VersionConflict"))
        // The event log keeps its lines a week: the refusal may be older.
        assertTrue(NameConflict.goesOnByItself(held, failed = true, retried = false, lastFailure = null))
        assertFalse(NameConflict.goesOnByItself(held, failed = true, retried = true, lastFailure = "VersionConflict"))
    }

    @Test
    fun `an install that stopped for another reason, or that has no way out, does not`() {
        assertFalse(NameConflict.goesOnByItself(held, failed = false, retried = false, lastFailure = "VersionConflict"))
        assertFalse(NameConflict.goesOnByItself(held, failed = true, retried = false, lastFailure = "Other(message=no space)"))
        assertFalse(NameConflict.goesOnByItself(held, failed = true, retried = false, lastFailure = InstallError.CopyOutOfSight(Way.REMOVE).toString()))
        assertFalse(NameConflict.goesOnByItself(held.copy(mode = PackageNameMode.OFF), failed = true, retried = false, lastFailure = "VersionConflict"))
        assertFalse(NameConflict.goesOnByItself(held.copy(seen = true), failed = true, retried = false, lastFailure = "VersionConflict"))
    }

    @Test
    fun `removing a copy is never advised while the game is installed here`() {
        for (mode in PackageNameMode.entries) for (moved in listOf(false, true)) {
            assertEquals(Way.KEPT, NameConflict.wayOut("com.example.game", mode, installed = true, movedToOurs = moved))
        }
    }

    @Test
    fun `the choice to keep the game's own name points to the option, not to a removal`() =
        assertEquals(Way.NAME_OPTION, NameConflict.wayOut("com.example.game", PackageNameMode.OFF, installed = false))

    @Test
    fun `a game whose choice has just become GamePort's name only has to be installed again`() =
        assertEquals(Way.INSTALL_AGAIN, NameConflict.wayOut("com.example.game", PackageNameMode.ON, installed = false, movedToOurs = true))

    @Test
    fun `removal is advised when no other name is left`() {
        assertEquals(Way.REMOVE, NameConflict.wayOut("com.example.game", PackageNameMode.AUTO, installed = false))
        for (mode in PackageNameMode.entries) assertEquals(Way.REMOVE, NameConflict.wayOut(RenamedPackages.nameFor(10), mode, installed = false))
    }

    @Test
    fun `the event log names the refusal as the error does`() = assertEquals(NameConflict.CONFLICT, InstallError.VersionConflict.toString())

    private fun patchedSet() = temp.newFolder("patched").also { File(it, "base.apk").writeText("base"); File(it, "split.apk").writeText("split") }
    private fun apksOf(folder: File) = folder.listFiles().orEmpty().associate { it.name to it.readText() }

    @Test
    fun `every patched file is replaced, and nothing else is left`() = runTest {
        val patched = patchedSet()
        val result = NameConflict.replaceAll(patched, patched.listFiles()!!.sorted(), File(temp.root, "work"), File(temp.root, "old")) { input, output -> output.writeText("renamed ${input.readText()}") }
        assertEquals(mapOf("base.apk" to "renamed base", "split.apk" to "renamed split"), apksOf(patched))
        assertTrue(result.all { it.isFile && it.parentFile == patched })
        assertEquals(listOf("patched"), temp.root.list()!!.toList())
    }

    @Test
    fun `a patch that fails half way leaves the patched files as they were`() = runTest {
        val patched = patchedSet()
        var done = 0
        val failure = runCatching {
            NameConflict.replaceAll(patched, patched.listFiles()!!.sorted(), File(temp.root, "work"), File(temp.root, "old")) { _, output -> if (done++ == 0) output.writeText("renamed") else throw IOException("full") }
        }.exceptionOrNull()
        assertEquals("full", failure?.message)
        assertEquals(mapOf("base.apk" to "base", "split.apk" to "split"), apksOf(patched))
        assertEquals(listOf("patched"), temp.root.list()!!.toList())
    }
}
