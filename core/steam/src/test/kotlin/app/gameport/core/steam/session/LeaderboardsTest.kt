package app.gameport.core.steam.session

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LeaderboardsTest {
    @Test
    fun `details travel as numbers, lowest byte first, the last one included`() {
        assertArrayEquals(byteArrayOf(1, 0, 0, 0, -2, -1, -1, -1), packDetails(listOf(1, -2)))
        assertEquals(listOf(1, -2), unpackDetails(packDetails(listOf(1, -2))))
        assertEquals(emptyList<Int>(), unpackDetails(ByteArray(0)))
        assertEquals(listOf(1), unpackDetails(byteArrayOf(1, 0, 0, 0, 9)))
    }
}
