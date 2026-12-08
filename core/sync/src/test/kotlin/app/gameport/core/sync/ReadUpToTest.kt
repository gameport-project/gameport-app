package app.gameport.core.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ReadUpToTest {
    @Test
    fun `reads at most the limit, and all of a shorter stream`() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        assertArrayEquals(byteArrayOf(1, 2, 3), bytes.inputStream().readUpTo(3))
        assertArrayEquals(bytes, bytes.inputStream().readUpTo(5))
        assertArrayEquals(bytes, bytes.inputStream().readUpTo(64))
    }
}
