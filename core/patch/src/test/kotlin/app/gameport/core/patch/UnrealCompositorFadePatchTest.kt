package app.gameport.core.patch

import app.gameport.core.patch.patches.UnrealCompositorFadePatch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

class UnrealCompositorFadePatchTest {

    private fun replaced(input: ByteArray, block: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val size = UnrealCompositorFadePatch.replace(input.inputStream(), out, block)
        assertEquals(out.size().toLong(), size)
        return out.toByteArray()
    }

    @Test
    fun theNameIsChangedWhereverItFallsAmongTheBlocks() {
        for (before in 0..200) {
            val prefix = ByteArray(before) { 'a'.code.toByte() }
            val suffix = "tail".toByteArray()
            val expected = prefix + UnrealCompositorFadePatch.HIDDEN + suffix
            assertArrayEquals(expected, replaced(prefix + UnrealCompositorFadePatch.NAME + suffix, 100))
        }
    }

    @Test
    fun aLibraryWithoutTheNameOrAlreadyPatchedIsUnchanged() {
        val data = ByteArray(300) { 'x'.code.toByte() } + UnrealCompositorFadePatch.HIDDEN
        assertArrayEquals(data, replaced(data, 100))
        assertArrayEquals(ByteArray(0), replaced(ByteArray(0), 100))
    }

    @Test
    fun bothStringsHaveTheSameLength() {
        assertEquals(UnrealCompositorFadePatch.NAME.size, UnrealCompositorFadePatch.HIDDEN.size)
    }
}
