package app.gameport.feature.ports

import org.junit.Assert.assertEquals
import org.junit.Test

class SteppedPlatformsTest {
    private val platforms = listOf("a", "b", "c")

    @Test
    fun movesOneTabAtATimeFromAll() {
        assertEquals(setOf("a"), steppedPlatforms(platforms, emptySet(), 1))
        assertEquals(setOf("b"), steppedPlatforms(platforms, setOf("a"), 1))
        assertEquals(emptySet<String>(), steppedPlatforms(platforms, setOf("a"), -1))
    }

    @Test
    fun stopsAtBothEndsAndKeepsTheChoice() {
        assertEquals(emptySet<String>(), steppedPlatforms(platforms, emptySet(), -1))
        assertEquals(setOf("c"), steppedPlatforms(platforms, setOf("c"), 1))
    }

    @Test
    fun startsFromTheFirstOfSeveralChosen() {
        assertEquals(setOf("c"), steppedPlatforms(platforms, setOf("b", "c"), 1))
    }
}
