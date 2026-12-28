package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.ports.DownloadPlan.Reason
import app.gameport.core.ports.DownloadPlan.Stop
import app.gameport.core.ports.DownloadPlan.Take
import app.gameport.core.steam.session.DepotFile
import app.gameport.core.steam.session.DepotListing
import app.gameport.core.steam.session.SteamDepot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPlanTest {
    private fun depot(id: Int, from: Int? = null, language: String? = null, low: Boolean = false) = SteamDepot(id, 1L, 1L, 1L, language, from, low)

    private fun files(vararg paths: String) = DepotListing.Files(paths.map { DepotFile(it, 10L) })

    private val halfLife = DataSource("steam", "steam", appId = 70, include = listOf("valve/**"), keyFiles = listOf("valve/liblist.gam"))

    private fun decide(listings: Map<SteamDepot, DepotListing>, source: DataSource = halfLife, wanted: Collection<SteamDepot> = listings.keys, awaited: Set<Int>? = null) =
        DownloadPlan.decide(listings, wanted, source, source.keyFiles, awaited)

    private fun ids(depots: Set<SteamDepot>) = depots.map { it.id }.toSet()

    private val base = depot(1)
    private val other = depot(2)

    @Test
    fun `a refused depot does not stop a game whose key files are in another`() {
        val plan = decide(mapOf(base to files("valve/liblist.gam"), other to DepotListing.Refused)) as Take
        assertEquals(setOf(1), ids(plan.depots))
        assertEquals("nothing is asked again of Steam", emptySet<SteamDepot>(), plan.untold)
    }

    @Test
    fun `an unreadable depot does not stop a game whose key files are in another, and is still tried`() {
        val plan = decide(mapOf(base to files("valve/liblist.gam"), other to DepotListing.Unreadable)) as Take
        assertEquals(setOf(1), ids(plan.depots))
        assertEquals(setOf(2), ids(plan.untold))
    }

    @Test
    fun `without the key files, the game stops with what is wrong with the depot`() {
        assertEquals(Stop(Reason.REFUSED), decide(mapOf(base to DepotListing.Refused, other to files("valve/pak1.pak"))))
        assertEquals(Stop(Reason.UNREADABLE), decide(mapOf(base to DepotListing.Unreadable, other to files("valve/pak1.pak"))))
        assertEquals("one of them may come another time", Stop(Reason.UNREADABLE), decide(mapOf(base to DepotListing.Unreadable, other to DepotListing.Refused)))
        assertEquals("no answer at all for a depot", Stop(Reason.UNREADABLE), decide(emptyMap(), wanted = listOf(base)))
    }

    @Test
    fun `a game whose every depot is refused is one the account does not own`() {
        val stop = decide(mapOf(base to DepotListing.Refused, other to DepotListing.Refused)) as Stop
        assertEquals(Reason.REFUSED, stop.reason)
        assertEquals(PortError.NOT_OWNED, DownloadPlan.errorOf(stop.reason, owned = null))
        assertEquals(PortError.NOT_OWNED, DownloadPlan.errorOf(stop.reason, owned = false))
        assertEquals("the licences say otherwise", PortError.DOWNLOAD, DownloadPlan.errorOf(stop.reason, owned = true))
        assertEquals("Steam did not say it refuses, the licences do", PortError.NOT_OWNED, DownloadPlan.errorOf(Reason.UNREADABLE, owned = false))
        assertEquals(PortError.DOWNLOAD, DownloadPlan.errorOf(Reason.UNREADABLE, owned = true))
        assertEquals(PortError.DOWNLOAD, DownloadPlan.errorOf(Reason.UNREADABLE, owned = null))
        assertEquals(PortError.NO_FILES, DownloadPlan.errorOf(Reason.NOTHING_FOR_PORT, owned = null))
    }

    @Test
    fun `a depot with nothing for the port is left out`() {
        val plan = decide(mapOf(base to files("valve/liblist.gam"), other to files("hl.exe"))) as Take
        assertEquals(setOf(1), ids(plan.depots))
        assertEquals(setOf(2), ids(plan.useless))
    }

    @Test
    fun `a game with nothing for the port is told so, and only proven when every depot was read`() {
        assertEquals(Stop(Reason.NOTHING_FOR_PORT, proven = true), decide(mapOf(base to files("hl.exe"), other to files())))
        assertEquals(Stop(Reason.NOTHING_FOR_PORT, proven = false), decide(mapOf(base to files("hl.exe"), depot(5, from = 80) to DepotListing.Refused)))
        assertEquals(Stop(Reason.UNREADABLE, proven = false), decide(mapOf(base to files("hl.exe"), other to DepotListing.Unreadable)))
    }

    @Test
    fun `the content with less violence is never taken, whatever Steam says of it`() {
        val low = depot(6, low = true)
        for (listing in listOf(files("valve/liblist.gam", "valve/pak2.pak"), DepotListing.Refused, DepotListing.Unreadable)) {
            val plan = decide(mapOf(base to files("valve/liblist.gam"), low to listing)) as Take
            assertEquals("$listing", setOf(1), ids(plan.depots))
            assertEquals("$listing", emptySet<SteamDepot>(), plan.untold + plan.useless + plan.notLent)
        }
        assertEquals("it is not what is wrong either", Stop(Reason.NOTHING_FOR_PORT, proven = true), decide(mapOf(base to files("hl.exe"), low to DepotListing.Refused)))
    }

    @Test
    fun `a depot that is named, refused and of less violence changes nothing to the install`() {
        // The manifest of Lambda1VR that was published names 6.
        val depots = listOf(base, other, depot(6, low = true))
        val named = DepotChoice.hinted(depots, listOf(1, 6), null)!!
        assertEquals("and the other depots are not looked into for that", listOf(1), named.map { it.id })
        val plan = decide(mapOf(base to files("valve/liblist.gam", "valve/pak0.pak"), depots[2] to DepotListing.Refused), wanted = depots.filter { it.id in listOf(1, 6) }) as Take
        assertEquals(setOf(1), ids(plan.depots))
    }

    private val episodeTwo = DataSource("ep2", "steam", appId = 420, include = listOf("episodic/**", "ep2/**"), keyFiles = listOf("episodic/gameinfo.txt", "ep2/gameinfo.txt"))

    @Test
    fun `Episode Two is taken without the depots of Episode One, and their game is added`() {
        val lent = depot(380, from = 380)
        val plan = decide(mapOf(depot(420) to files("ep2/gameinfo.txt"), lent to DepotListing.Refused), episodeTwo) as Take
        assertEquals(setOf(420), ids(plan.depots))
        assertEquals(setOf(380), ids(plan.notLent))
        val again = decide(mapOf(depot(420) to files("ep2/gameinfo.txt"), lent to DepotListing.Refused), episodeTwo, wanted = listOf(lent), awaited = setOf(420)) as Take
        assertTrue(again.depots.isEmpty())
        assertEquals("nor when only that part is still to come", setOf(380), ids(again.notLent))
        val whole = decide(mapOf(depot(420) to files("ep2/gameinfo.txt"), lent to files("episodic/gameinfo.txt")), episodeTwo) as Take
        assertEquals(setOf(420, 380), ids(whole.depots))
        assertEquals(emptySet<SteamDepot>(), whole.notLent)
    }

    @Test
    fun `without key files, a part that is nowhere stops the game when a depot is missing`() {
        val source = episodeTwo.copy(keyFiles = emptyList())
        assertTrue(decide(mapOf(base to files("ep2/a", "episodic/b"), other to DepotListing.Refused), source) is Take)
        assertEquals(Stop(Reason.REFUSED), decide(mapOf(base to files("ep2/a"), other to DepotListing.Refused), source))
        assertTrue("nothing is missing, what is lacking is said at the end", decide(mapOf(base to files("ep2/a")), source) is Take)
    }

    @Test
    fun `a game already there only stops for a depot that is waited for`() {
        val voices = depot(72, language = "french")
        assertEquals(Stop(Reason.REFUSED), decide(mapOf(voices to DepotListing.Refused), awaited = setOf(72)))
        assertEquals(setOf(72), ids((decide(mapOf(voices to files("valve/sound/a.wav")), awaited = setOf(72)) as Take).depots))
        assertEquals("voices the port does not read", setOf(72), ids((decide(mapOf(voices to files("platform/a.txt")), awaited = setOf(72)) as Take).useless))
        val never = decide(mapOf(other to DepotListing.Refused), awaited = setOf(1)) as Take
        assertTrue("an update does not fail for a depot that never came", never.depots.isEmpty() && never.untold.isEmpty())
        assertEquals(Stop(Reason.UNREADABLE), decide(mapOf(base to DepotListing.Unreadable), awaited = setOf(1)))
    }

    private val incomplete = PortInstallState.Failed(PortError.GAME_INCOMPLETE, mapOf("en" to "Episode Two"), "episodic/gameinfo.txt", mapOf("en" to "Episode One"))

    private fun aside(error: PortError, voices: Boolean = false) = DownloadPlan.Aside(PortInstallState.Failed(error), voices)

    @Test
    fun `what was asked for says what it lacks when the game that has it is not owned`() {
        assertEquals(incomplete, DownloadPlan.outcome(incomplete, aside(PortError.NOT_OWNED)))
        assertEquals(incomplete, DownloadPlan.outcome(incomplete, null))
        assertEquals("it could have come", PortError.NOT_ENOUGH_SPACE, DownloadPlan.outcome(incomplete, aside(PortError.NOT_ENOUGH_SPACE))?.error)
        assertNull("nothing lacks without it", DownloadPlan.outcome(null, aside(PortError.DOWNLOAD)))
        assertNull(DownloadPlan.outcome(null, null))
        assertEquals("the voices were asked for", PortError.DOWNLOAD, DownloadPlan.outcome(null, aside(PortError.DOWNLOAD, voices = true))?.error)
        assertEquals(incomplete, DownloadPlan.outcome(incomplete, aside(PortError.DOWNLOAD, voices = true)))
    }
}
