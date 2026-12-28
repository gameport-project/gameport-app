package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.steam.session.DepotFile
import app.gameport.core.steam.session.SteamDepot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DepotChoiceTest {
    private fun depot(id: Int, language: String? = null, from: Int? = null) = SteamDepot(id, 1L, 1L, 1L, language, from)

    private val mafia = listOf(depot(1), depot(2, "english"), depot(3, "french"))

    @Test
    fun `English is a language like another when the game has a depot for it`() {
        assertEquals("english", DepotChoice.language(mafia, null))
        assertEquals("french", DepotChoice.language(mafia, "french"))
        assertEquals("a language the game does not have", "english", DepotChoice.language(mafia, "german"))
        assertNull(DepotChoice.language(listOf(depot(1), depot(3, "french")), null))
    }

    @Test
    fun `the depots the catalog names come in the language of the player`() {
        assertEquals(listOf(1, 2), DepotChoice.hinted(mafia, listOf(1, 2), "english")!!.map { it.id })
        assertEquals(listOf(1, 3), DepotChoice.hinted(mafia, listOf(1, 2), "french")!!.map { it.id })
        assertEquals("the base alone is named", listOf(1, 2), DepotChoice.hinted(mafia, listOf(1), "english")!!.map { it.id })
        assertNull(DepotChoice.hinted(mafia, emptyList(), "english"))
        assertNull("one is no longer there", DepotChoice.hinted(mafia, listOf(1, 9), "english"))
    }

    @Test
    fun `the content with less violence is dropped from what the catalog names`() {
        val depots = listOf(depot(1), depot(2), SteamDepot(6, 1L, 1L, 1L, lowViolence = true), SteamDepot(8, 1L, 1L, 1L, "german", lowViolence = true))
        assertEquals("the rest of what is named stands", listOf(1), DepotChoice.hinted(depots, listOf(1, 6), null)!!.map { it.id })
        assertEquals("not as voices either", listOf(1), DepotChoice.hinted(depots, listOf(1, 6), "german")!!.map { it.id })
        assertNull("nothing else is named", DepotChoice.hinted(depots, listOf(6), null))
    }

    private fun listed(depot: SteamDepot, vararg paths: String) = depot to paths.map { DepotFile(it, 10L) }

    @Test
    fun `Episode Two takes the folder of Episode One from the depots it is lent`() {
        val source = DataSource("ep2", "steam", include = listOf("episodic/**", "ep2/**"), keyFiles = listOf("episodic/gameinfo.txt", "ep2/gameinfo.txt"))
        val own = mapOf(listed(depot(420), "ep2/gameinfo.txt", "ep2/ep2_pak_dir.vpk"))
        val lacking = DepotChoice.lacking(source, own.values.flatten().map { it.path }, source.keyFiles)
        assertEquals(listOf("episodic/**"), lacking)
        val lent = mapOf(listed(depot(380, from = 380), "episodic/gameinfo.txt"), listed(depot(389, from = 380), "episodic/ep1_pak_dir.vpk"), listed(depot(221, from = 220), "hl2/gameinfo.txt"))
        assertEquals(listOf(380, 389), DepotChoice.holding(lent, lacking, "").map { it.id })
        assertEquals("nothing is lacking with them", emptyList<String>(), DepotChoice.lacking(source, (own + lent).values.flatten().map { it.path }, source.keyFiles))
        assertEquals("one Steam does not give", emptySet<SteamDepot>(), DepotChoice.holding(mapOf(depot(380, from = 380) to null), lacking, ""))
    }

    @Test
    fun `Counter-Strike has some files of Half-Life itself, and still takes the game`() {
        val source = DataSource("steam", "steam", include = listOf("valve/**", "cstrike/**"), keyFiles = listOf("cstrike/liblist.gam"))
        val proofs = listOf("cstrike/liblist.gam", "valve/liblist.gam")
        assertEquals(listOf("valve/**"), DepotChoice.lacking(source, listOf("cstrike/liblist.gam", "valve/a.txt"), proofs))
        assertEquals(emptyList<String>(), DepotChoice.lacking(source, listOf("cstrike/liblist.gam", "Valve/LibList.gam"), proofs))
    }

    @Test
    fun `the depots of the real games come in the language of the player`() {
        // The depots of Mafia and of STALKER as Steam publishes them: see AppDepotsTest.
        val mafia = listOf(depot(40996, "english"), depot(40997, "french"), depot(40998, "german"), depot(746465))
        assertEquals("english", DepotChoice.language(mafia, SteamLanguage.chosen("auto", "en")))
        assertEquals(listOf(40996, 746465), DepotChoice.hinted(mafia, listOf(40996, 746465), "english")!!.map { it.id }.sorted())
        assertEquals(listOf(40997, 746465), DepotChoice.hinted(mafia, listOf(40996, 746465), DepotChoice.language(mafia, "french"))!!.map { it.id }.sorted())
        val stalker = listOf(depot(41701), depot(41702, "russian"), depot(41703), depot(41704, "english"), depot(41705, "french"))
        assertEquals(listOf(41701, 41703, 41704), DepotChoice.hinted(stalker, listOf(41701, 41703, 41704), DepotChoice.language(stalker, null))!!.map { it.id }.sorted())
        assertEquals(listOf(41701, 41703, 41705), DepotChoice.hinted(stalker, listOf(41701, 41703, 41704), "french")!!.map { it.id }.sorted())
    }
}
