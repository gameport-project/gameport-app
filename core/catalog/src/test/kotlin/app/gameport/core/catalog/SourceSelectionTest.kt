package app.gameport.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceSelectionTest {
    private fun source(id: String, required: Boolean = false, requires: List<String> = emptyList()) =
        DataSource(id, "steam", appId = 1, required = required, requires = requires)

    // The shape of SourceVR: Half-Life 2 is the base, the others need it.
    private val series = DataSpec(
        sources = listOf(source("hl2", required = true), source("portal", requires = listOf("hl2")), source("ep1", requires = listOf("hl2")), source("ep2", requires = listOf("ep1"))),
    )

    @Test
    fun `a required source is always taken, and cannot be unticked`() {
        val selection = SourceSelections.resolve(series, emptySet())
        assertEquals(setOf("hl2"), selection.taken)
        assertTrue("hl2" in selection.forced)
        assertTrue(selection.complete)
    }

    @Test
    fun `a source takes along what it requires, even through another`() {
        val selection = SourceSelections.resolve(series, setOf("ep2"))
        assertEquals(setOf("hl2", "ep1", "ep2"), selection.taken)
        assertTrue("ep1" in selection.forced)
        assertFalse("ep2" in selection.forced)
    }

    @Test
    fun `a choice that is not a source of the port is ignored`() {
        assertEquals(setOf("hl2"), SourceSelections.resolve(series, setOf("nothing")).taken)
    }

    @Test
    fun `one of these needs at least one of them`() {
        val either = DataSpec(sources = listOf(source("steam"), DataSource("own", "user-folder", required = false)), anyOf = listOf("steam", "own"))
        assertFalse(SourceSelections.resolve(either, emptySet()).complete)
        assertTrue(SourceSelections.resolve(either, setOf("own")).complete)
        assertTrue(SourceSelections.resolve(either, setOf("steam", "own")).complete)
    }

    @Test
    fun `a port with only optional sources needs one to be taken`() {
        val optional = DataSpec(sources = listOf(source("a"), source("b")))
        assertFalse(SourceSelections.resolve(optional, emptySet()).complete)
        assertTrue(SourceSelections.resolve(optional, setOf("b")).complete)
    }
}
