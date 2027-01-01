package app.gameport.feature.library

import app.gameport.core.model.CompatLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class CompatFilterTest {
    private val levels = listOf(CompatLevel.WORKS, CompatLevel.OFFLINE_ONLY, CompatLevel.MIXED, CompatLevel.FAILS, null)

    private fun kept(filter: CompatFilter) = levels.filter(filter::accepts)

    @Test
    fun `each answer keeps the games the store keeps for it`() {
        assertEquals(levels, kept(CompatFilter.ALL))
        assertEquals(listOf(CompatLevel.WORKS, CompatLevel.OFFLINE_ONLY, CompatLevel.MIXED), kept(CompatFilter.COMPATIBLE))
        assertEquals(listOf(CompatLevel.FAILS), kept(CompatFilter.INCOMPATIBLE))
        assertEquals(listOf(null), kept(CompatFilter.UNREPORTED))
    }
}
