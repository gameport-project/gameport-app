package app.gameport.core.steam.session

import `in`.dragonbra.javasteam.types.KeyValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** On what Steam publishes about each app (its `depots`, as read on 2026-12-28): values made up for a test once hid that the depots of the episodes are marked 2. */
class AppDepotsTest {
    private fun app(id: Int): KeyValue = KeyValue.loadFromString(javaClass.getResource("/steam-apps/$id.vdf")!!.readText())!!.also { assertEquals("$id", it.name) }

    private fun own(id: Int, branch: String = "public") = SteamAppFiles.ownDepots(app(id), branch).associate { it.id to it.language }

    @Test
    fun `Episode Two is lent the depots of Episode One and of Half-Life 2`() {
        val lent = SteamAppFiles.lentDepots(app(420), 420)
        assertEquals("the folder episodic is in these", 380, lent[380])
        assertEquals(380, lent[389])
        assertEquals(220, lent[221])
        assertFalse("not for Windows", 223 in lent || 224 in lent)
        assertEquals(setOf(420, 421, 422, 423, 424), own(420).keys)
        assertEquals("french", own(420)[421])
        assertEquals("Episode One has them itself", setOf(380, 389), own(380).filterValues { it == null }.keys)
        assertTrue(SteamAppFiles.lentDepots(app(380), 380).values.all { it == 220 })
    }

    @Test
    fun `Counter-Strike is lent Half-Life, without the runtimes of Windows nor the content with less violence`() {
        val lent = SteamAppFiles.lentDepots(app(10), 10)
        assertEquals(setOf(1, 2, 3, 72, 73, 74, 75, 77, 78, 79, 141), lent.keys)
        assertEquals(setOf(70), lent.values.toSet())
        assertEquals(setOf(11, 95), own(10).filterValues { it == null }.keys)
        assertTrue("Half-Life has them itself", own(70).filterValues { it == null }.keys.containsAll(listOf(1, 2, 3)))
    }

    @Test
    fun `the content with less violence of Half-Life is known as such`() {
        val low = SteamAppFiles.ownDepots(app(70), "public").filter { it.lowViolence }.map { it.id }
        assertTrue("$low", 6 in low && 1 !in low)
    }

    @Test
    fun `the runtimes of Windows are never files of a game`() {
        for (id in listOf(10, 70, 40990)) assertTrue("$id", SteamAppFiles.lentDepots(app(id), id).values.none { it == 228980 })
        assertEquals(emptyMap<Int, Int>(), SteamAppFiles.lentDepots(app(40990), 40990))
    }

    @Test
    fun `Mafia is a depot for each language, English included`() {
        val depots = own(40990)
        assertEquals("english", depots[40996])
        assertEquals("the rest is almost nothing", setOf(746465), depots.filterValues { it == null }.keys)
        assertFalse("the content of an extra", 40991 in depots)
    }

    @Test
    fun `STALKER has its base and a depot for each language, English included`() {
        val depots = own(41700)
        assertEquals(setOf(41701, 41703), depots.filterValues { it == null }.keys)
        assertEquals("english", depots[41704])
        assertEquals("french", depots[41705])
    }

    @Test
    fun `Entropy Zero is one depot, for Windows`() {
        assertEquals(setOf(714071), own(714070).keys)
        assertEquals(emptyMap<Int, String?>(), own(714070, "a branch it does not have"))
    }
}
