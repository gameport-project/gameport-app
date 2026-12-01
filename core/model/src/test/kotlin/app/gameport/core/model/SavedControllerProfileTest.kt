package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedControllerProfileTest {
    private val mix = SavedControllerProfile("Mon mix", mapOf("left:view" to "left:menu", "right:a" to "right:b,right:a"))
    private val preset = SavedControllerProfile("Faces", mapOf("left:x" to "left:x"), ControllerPreset.entries.first().key)

    @Test
    fun `profiles survive being written and read again`() {
        val back = SavedControllerProfiles.decode(SavedControllerProfiles.encode(listOf(mix, preset)))
        assertEquals(listOf(mix, preset), back)
    }

    @Test
    fun `an empty text holds no profile`() {
        assertEquals(emptyList<SavedControllerProfile>(), SavedControllerProfiles.decode(""))
    }

    @Test
    fun `a name cannot carry the characters that break the text`() {
        assertEquals("ab c", SavedControllerProfiles.cleanName("  a\tb\n c\r "))
        assertEquals(SavedControllerProfiles.MAX_NAME, SavedControllerProfiles.cleanName("x".repeat(100)).length)
        val back = SavedControllerProfiles.decode(SavedControllerProfiles.encode(listOf(mix.copy(name = "a\tb"))))
        assertEquals("ab", back.single().name)
    }

    @Test
    fun `a line with no name or an unknown preset is cleaned, not kept as it is`() {
        val back = SavedControllerProfiles.decode("\tleft:x=left:x\t\nOK\tleft:x=left:x\tnot-a-preset")
        assertEquals(1, back.size)
        assertEquals("", back.single().preset)
    }

    @Test
    fun `saving under a name already taken replaces that profile where it stands`() {
        val list = listOf(mix, preset)
        val updated = SavedControllerProfiles.with(list, mix.copy(name = "MON MIX", overrides = mapOf("a:b" to "c:d")))
        assertEquals(2, updated.size)
        assertEquals("MON MIX", updated[0].name)
        assertEquals(mapOf("a:b" to "c:d"), updated[0].overrides)
        assertEquals(preset, updated[1])
    }

    @Test
    fun `a new name is added at the end and the oldest goes when the list is full`() {
        var list = emptyList<SavedControllerProfile>()
        repeat(SavedControllerProfiles.MAX + 3) { i -> list = SavedControllerProfiles.with(list, SavedControllerProfile("p$i", mapOf("a:b" to "c:d"))) }
        assertEquals(SavedControllerProfiles.MAX, list.size)
        assertEquals("p3", list.first().name)
        assertEquals("p${SavedControllerProfiles.MAX + 2}", list.last().name)
    }

    @Test
    fun `a blank name saves nothing`() {
        assertTrue(SavedControllerProfiles.with(listOf(mix), mix.copy(name = "   ")) == listOf(mix))
    }

    @Test
    fun `deleting ignores the case of the name`() {
        assertEquals(listOf(preset), SavedControllerProfiles.without(listOf(mix, preset), "mon MIX"))
    }
}
