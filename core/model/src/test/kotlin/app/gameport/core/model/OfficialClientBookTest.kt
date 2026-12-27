package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialClientBookTest {
    private val fine = OfficialClientConditions(network = true, connection = SteamConnection.ONLINE, sessionAlive = true, takenElsewhere = false, allowed = true)
    private val refused = OfficialClientProblem.REFUSED

    private fun OfficialClientBook.fails(appId: Int = 10, problem: OfficialClientProblem = refused, build: String = "a", at: Long = 1_000, day: String = "2026-12-26", send: Boolean = true) =
        failed(appId, problem, 5, build, at, day, send)

    @Test
    fun `a failure counts only when the device and GamePort's own session were fine`() {
        for (problem in OfficialClientProblem.entries.filterNot { it.local }) assertEquals(problem, OfficialClientRule.problemOf(problem.code, 0, fine))
        val unfair = listOf(
            fine.copy(network = false), fine.copy(sessionAlive = false), fine.copy(takenElsewhere = true), fine.copy(allowed = false),
            fine.copy(connection = SteamConnection.OFFLINE_MODE), fine.copy(connection = SteamConnection.CONNECTING), fine.copy(connection = SteamConnection.UNREACHABLE),
        )
        for (conditions in unfair) for (problem in OfficialClientProblem.entries) assertNull("$conditions", OfficialClientRule.problemOf(problem.code, 0, conditions))
    }

    @Test
    fun `what is not the client's doing is not counted`() {
        for (reason in listOf(null, "", "late", "not_listed", "other_account", "no_session", "storage", "no_file", "something new")) assertNull(OfficialClientRule.problemOf(reason, 0, fine))
        // Steam could not answer right now, or gave the session to another device.
        for (result in listOf(3, 6, 10, 16, 20, 34, 48, 50)) assertNull(OfficialClientRule.problemOf("refused", result, fine))
        assertEquals(refused, OfficialClientRule.problemOf("refused", 5, fine))
        // The number of a download is the answer of a server, not one of Steam's results.
        assertEquals(OfficialClientProblem.DOWNLOAD_FAILED, OfficialClientRule.problemOf("download_failed", 404, fine))
    }

    @Test
    fun `what says nothing of the client is told to the player and never sent`() {
        val local = OfficialClientProblem.entries.filter { it.local }
        assertEquals(listOf("late", "not_listed", "other_account", "storage", "no_session", "no_file"), local.map { it.code })
        for (problem in local) {
            assertFalse(problem.uncertain)
            val book = OfficialClientBook().fails(problem = problem, send = !problem.local).runEnded(10)
            assertEquals(setOf(10), book.toTell("a"))
            assertTrue(book.unsent.isEmpty())
        }
    }

    @Test
    fun `the player is told whatever the cause, unless the choice is off, paused or of another account`() {
        // GamePort without a connection has no session to give: that is told, though nothing is counted.
        val alone = fine.copy(network = false, sessionAlive = false, connection = SteamConnection.UNREACHABLE)
        for (problem in OfficialClientProblem.entries) {
            assertEquals(problem, OfficialClientRule.toldOf(problem.code, alone))
            assertNull(OfficialClientRule.problemOf(problem.code, 0, alone))
            assertNull(OfficialClientRule.toldOf(problem.code, fine.copy(allowed = false)))
        }
        for (reason in listOf(null, "", "something new")) assertNull(OfficialClientRule.toldOf(reason, fine))
    }

    @Test
    fun `the player is told once the run is over, and once until something changes`() {
        val failed = OfficialClientBook().fails()
        assertEquals(emptySet<Int>(), failed.toTell("a"))
        val over = failed.runEnded(10)
        assertEquals(setOf(10), over.toTell("a"))
        // Another failure before the answer does not take the window away.
        assertEquals(setOf(10), over.fails(at = 5_000).toTell("a"))
        val told = over.answered(10)
        assertEquals(emptySet<Int>(), told.fails(at = 9_000).runEnded(10).toTell("a"))
        // A run where the client worked, or the option chosen again.
        assertEquals(setOf(10), told.cleared(10).fails(at = 9_000).runEnded(10).toTell("a"))
        // Another build of the client.
        assertEquals(setOf(10), told.fails(at = 9_000, build = "b").runEnded(10).toTell("b"))
        // Another game.
        assertEquals(setOf(11), told.fails(appId = 11).runEnded(11).toTell("a"))
    }

    @Test
    fun `what was said of an older build or before a success is not shown`() {
        val over = OfficialClientBook().fails().runEnded(10)
        assertEquals(emptySet<Int>(), over.toTell("b"))
        assertEquals(emptySet<Int>(), over.cleared(10).toTell("a"))
    }

    @Test
    fun `nothing is told of another account, a paused or removed choice, or an older build`() {
        val over = OfficialClientBook().fails().runEnded(10)
        val chosen = { _: Int -> GameSettings(officialClientAccount = 5) }
        val nothing = GameDefaultsList()
        assertEquals(setOf(10), over.toTell("a", 5, chosen, nothing))
        assertEquals(emptySet<Int>(), over.toTell("a", 6, chosen, nothing))
        assertEquals(emptySet<Int>(), over.toTell("a", 0, chosen, nothing))
        assertEquals(emptySet<Int>(), over.toTell("b", 5, chosen, nothing))
        assertEquals(emptySet<Int>(), over.toTell("a", 5, { GameSettings() }, nothing))
        for (paused in listOf("""{"v":1,"official_client":"off","games":{}}""", """{"v":1,"games":{"10":{"official_client":"off"}}}"""))
            assertEquals(emptySet<Int>(), over.toTell("a", 5, chosen, GameDefaultsList.fromRelay(paused)!!))
        // The run is not over yet.
        assertEquals(emptySet<Int>(), OfficialClientBook().fails().toTell("a", 5, chosen, nothing))
    }

    @Test
    fun `a run whose end was never told is over after a while, unless the game still runs`() {
        val failed = OfficialClientBook().fails(at = 1_000)
        assertEquals(emptySet<Int>(), failed.settled(2_000, emptySet()).toTell("a"))
        val later = 1_001 + OfficialClientBook.START_MS
        assertEquals(emptySet<Int>(), failed.settled(later, setOf(10)).toTell("a"))
        assertEquals(setOf(10), failed.settled(later, emptySet()).toTell("a"))
    }

    @Test
    fun `an uncertain end is sent apart and never told`() {
        val book = OfficialClientBook().fails(problem = OfficialClientProblem.ENDED_EARLY)
        assertTrue(book.notices.isEmpty())
        assertEquals(listOf("ended_early"), book.unsent.map { it.problem })
        // It does not keep a real failure of the same day from being told and sent.
        val both = book.fails()
        assertEquals(listOf("ended_early", "refused"), both.unsent.map { it.problem })
        assertEquals(setOf(10), both.notices.keys)
    }

    @Test
    fun `one failure is sent for a game, a build and a day`() {
        val once = OfficialClientBook().fails()
        assertEquals(1, once.fails().fails(problem = OfficialClientProblem.NO_ANSWER).unsent.size)
        assertEquals(1, once.sent(once.unsent[0]).fails().let { it.unsent.size + 1 })
        assertEquals(2, once.fails(day = "2026-12-27").unsent.size)
        assertEquals(2, once.fails(build = "b").unsent.size)
        assertEquals(2, once.fails(appId = 11).unsent.size)
        // A player who shares nothing: nothing waits, and they are told all the same.
        val quiet = OfficialClientBook().fails(send = false)
        assertTrue(quiet.unsent.isEmpty())
        assertEquals(setOf(10), quiet.notices.keys)
    }

    @Test
    fun `what waited more than a day is dropped, and the book is read back`() {
        val book = OfficialClientBook().fails(at = 1_000)
        assertEquals(book, book.withoutOld(2_000))
        assertTrue(book.withoutOld(1_001 + OfficialClientBook.KEEP_MS).unsent.isEmpty())
        assertEquals(book, OfficialClientBook.fromJson(book.toJson()))
        assertEquals(OfficialClientBook(), OfficialClientBook.fromJson("not json"))
    }

    @Test
    fun `the message holds these fields and nothing else`() {
        val event = OfficialClientBook().fails().unsent.single()
        val once = "0123456789abcdef0123456789abcdef"
        assertEquals(
            """{"v":1,"appId":10,"reason":"refused","result":5,"build":"a","app":"0.9.9","device":"quest","model":"Quest 3","once":"$once"}""",
            OfficialClientMessage(event, "0.9.9", "quest", "Quest 3", "", once).toJson(),
        )
    }

    @Test
    fun `the pause of the console can only take the client away, and leaves the choice as it is`() {
        val chosen = GameSettings(officialClientAccount = 5)
        fun list(text: String) = GameDefaultsList.fromRelay(text)!!
        val nothing = list("""{"v":1,"games":{}}""")
        val everyGame = list("""{"v":1,"official_client":"off","games":{}}""")
        val oneGame = list("""{"v":1,"games":{"10":{"official_client":"off"}}}""")
        assertTrue(OfficialSteamClient.runs(chosen, 5, 10, nothing))
        assertTrue(OfficialSteamClient.runs(chosen, 5, 10, GameDefaultsList()))
        assertFalse(OfficialSteamClient.runs(chosen, 5, 10, everyGame))
        assertFalse(OfficialSteamClient.runs(chosen, 5, 10, oneGame))
        assertTrue(OfficialSteamClient.runs(chosen, 5, 11, oneGame))
        assertTrue(OfficialSteamClient.allowed(chosen, 5))
        // Whatever the console says, a choice that is off, or another account's, stays so.
        for (word in listOf("on", "off", "true", "")) {
            val said = list("""{"v":1,"official_client":"$word","games":{"10":{"official_client":"$word"}}}""")
            assertFalse(OfficialSteamClient.runs(GameSettings(), 5, 10, said))
            assertFalse(OfficialSteamClient.runs(chosen, 6, 10, said))
        }
        // A value that is not one pauses nothing and loses nothing of the list.
        assertFalse(list("""{"v":1,"official_client":{"x":1},"games":{"10":{"official_client":[1]}}}""").pausesOfficialClient(10))
    }
}
