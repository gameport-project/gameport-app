package app.gameport.core.patch

import app.gameport.core.patch.patches.VersionCodePatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VersionCodePatchTest {
    private val offset = VersionCodePatch.offset

    @Test
    fun `a game never patched gets the offset`() = assertEquals(328 + offset, VersionCodePatch.raisedCode(328, 328, null))

    @Test
    fun `a game patched before keeps its higher code`() {
        // Higher than what the offset gives, whatever it has grown to.
        val before = 328 + offset + 1
        assertEquals(before, VersionCodePatch.raisedCode(328, before, null))
    }

    @Test
    fun `an update from Steam is never lower than the installed game`() {
        // Steam's next build is 329, which would only reach 329 + offset: one less than what is installed, whatever the offset has grown to.
        val installed = 329 + offset + 1
        assertEquals(installed, VersionCodePatch.raisedCode(329, 329, installed.toLong()))
    }

    @Test
    fun `an update that goes beyond the installed code gets the offset`() = assertEquals(1000 + offset, VersionCodePatch.raisedCode(1000, 1000, 500L))

    @Test
    fun `a code that would not fit is left alone`() = assertNull(VersionCodePatch.raisedCode(Int.MAX_VALUE - 1, Int.MAX_VALUE - 1, null))

    @Test
    fun `a game with expansion files keeps the code it came with`() = assertEquals(964, VersionCodePatch.raisedCode(964, 964, null, keep = true))

    @Test
    fun `a game with expansion files is never given a lower code than it has, which Android refuses`() {
        assertEquals(1034, VersionCodePatch.raisedCode(964, 1034, 1034L, keep = true))
        assertEquals(1034, VersionCodePatch.raisedCode(964, 964, 1034L, keep = true))
    }

    @Test
    fun `a newer build of a game with expansion files takes its own code, not an offset over it`() = assertEquals(970, VersionCodePatch.raisedCode(970, 970, 964L, keep = true))
}
