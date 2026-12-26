package app.gameport.core.install

import app.gameport.core.install.ExpansionVerdict.State
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LeftoverCleanupTest {
    @get:Rule val folder = TemporaryFolder()

    private val build = mapOf(1 to 10L)
    private fun download(installed: Boolean = true, incomplete: Boolean = false, marker: Boolean = false, running: Boolean = false, nothing: Boolean = true, complete: Boolean = false) =
        LeftoverCleanup.download(installed, incomplete, marker, running, nothing, complete)
    private fun staged(incomplete: Boolean = false, download: Boolean = false, requested: Boolean = false, running: Boolean = false, complete: Boolean = true) =
        LeftoverCleanup.staged(incomplete, download, requested, running, complete)
    private fun complete(verdict: ExpansionVerdict?, manifests: Map<Int, Long>? = build, updatedAt: Long? = 5L) = LeftoverCleanup.complete(verdict, manifests, updatedAt)
    private fun said(state: State = State.COMPLETE, expected: Int = 3) = ExpansionVerdict(state, build, expected = expected, packageUpdatedAt = 5L)
    private fun file(root: File, path: String, text: String) = File(root, path).apply { parentFile?.mkdirs() }.writeText(text)

    @Test
    fun `the download of an installed game goes when it holds nothing for the game, or when the game has everything`() {
        assertTrue(download())
        assertTrue(download(nothing = false, complete = true))
    }

    @Test
    fun `a download that may be the only copy of the data stays, installed or not`() = assertFalse(download(nothing = false))

    @Test
    fun `a download that can still be of use stays`() {
        assertFalse(download(installed = false, complete = true))
        assertFalse(download(incomplete = true, complete = true))
        assertFalse(download(marker = true, complete = true))
        assertFalse(download(running = true, complete = true))
    }

    @Test
    fun `an install cut short while its files are placed keeps its download and goes on`() {
        // The game is on the device and still in the list from before, but it is marked as without its data.
        assertFalse(download(incomplete = true, nothing = false))
        assertEquals(InterruptedWork.Resume.DOWNLOAD, InterruptedWork.resume(installed = false, hasUpdateMarker = false, paused = false, failed = false, running = false))
    }

    @Test
    fun `the files that waited for a game go only once the game has everything`() {
        assertTrue(staged())
        assertFalse(staged(complete = false))
        assertFalse(staged(incomplete = true))
        assertFalse(staged(download = true))
        assertFalse(staged(requested = true))
        assertFalse(staged(running = true))
    }

    @Test
    fun `the game's word counts only for this build and since its last install`() {
        assertTrue(complete(said()))
        assertFalse(complete(null))
        assertFalse(complete(said(State.MISSING)))
        assertFalse(complete(said(State.UNKNOWN)))
        assertFalse(complete(said(expected = 0)))
        assertFalse(complete(said(), manifests = mapOf(1 to 11L)))
        assertFalse(complete(said(), updatedAt = 6L))
        assertFalse(complete(said(), updatedAt = null))
    }

    @Test
    fun `the copy kept aside goes only when the game has it all`() {
        assertTrue(LeftoverCleanup.aside(steppingAside = false, running = false, complete = true, allPresent = true))
        assertFalse(LeftoverCleanup.aside(steppingAside = true, running = false, complete = true, allPresent = true))
        assertFalse(LeftoverCleanup.aside(steppingAside = false, running = true, complete = true, allPresent = true))
        assertFalse(LeftoverCleanup.aside(steppingAside = false, running = false, complete = false, allPresent = true))
        assertFalse(LeftoverCleanup.aside(steppingAside = false, running = false, complete = true, allPresent = false))
    }

    @Test
    fun `a file kept aside is found under its path or by its size, and an extra content that is nowhere is missed`() {
        val kept = folder.newFolder("kept")
        val game = folder.newFolder("game")
        file(kept, "main.5.com.example.game.obb", "12345")
        file(kept, "assets/a", "123")
        file(game, "main.6.com.example.game.obb", "12345")
        file(game, "assets/a", "1234")
        assertTrue(LeftoverCleanup.allPresent(kept, game))
        file(kept, "extra.pak", "1234567")
        assertFalse(LeftoverCleanup.allPresent(kept, game))
        assertFalse(LeftoverCleanup.allPresent(kept, File(game, "nowhere")))
    }

    @Test
    fun `what waited for a game is moved away whole, and the size counts every folder`() {
        val root = folder.newFolder("handoff")
        file(root, "com.example.game/assets/a", "12345")
        file(root, "com.example.game/b", "123")
        val away = File(folder.root, "leftover-1-1")
        assertFalse(HandoffStaging(root).moveAway("../kept", away))
        assertTrue(HandoffStaging(root).moveAway("com.example.game", away))
        assertTrue(HandoffStaging(root).staged("com.example.game").isEmpty())
        assertEquals(8L, LeftoverCleanup.bytesOf(away))
    }
}
