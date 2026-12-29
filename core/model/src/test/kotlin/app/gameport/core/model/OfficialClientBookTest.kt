package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialClientBookTest {
    private val fine = OfficialClientConditions(network = true, connection = SteamConnection.ONLINE, sessionAlive = true, takenElsewhere = false, allowed = true)
    private val refused = OfficialClientProblem.REFUSED

    private fun OfficialClientBook.fails(appId: Int = 10, problem: OfficialClientProblem = refused, build: String = "a", at: Long = 1_000, day: String = "2026-12-26") =
        failed(appId, problem, 5, build, at, day)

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
    fun `an uncertain end does not keep a real failure of the same day from being sent`() {
        val book = OfficialClientBook().fails(problem = OfficialClientProblem.ENDED_EARLY).fails()
        assertEquals(listOf("ended_early", "refused"), book.unsent.map { it.problem })
    }

    @Test
    fun `one failure is sent for a game, a build and a day`() {
        val once = OfficialClientBook().fails()
        assertEquals(1, once.fails().fails(problem = OfficialClientProblem.NO_ANSWER).unsent.size)
        assertEquals(0, once.sent(once.unsent[0]).fails().unsent.size)
        assertEquals(2, once.fails(day = "2026-12-27").unsent.size)
        assertEquals(2, once.fails(build = "b").unsent.size)
        assertEquals(2, once.fails(appId = 11).unsent.size)
    }

    @Test
    fun `what waited more than a day is dropped, and the book is read back`() {
        val book = OfficialClientBook().fails(at = 1_000).endedEarly(10, "a")
        assertEquals(book, book.withoutOld(2_000))
        assertTrue(book.withoutOld(1_001 + OfficialClientBook.KEEP_MS).unsent.isEmpty())
        assertEquals(book, OfficialClientBook.fromJson(book.toJson()))
        assertEquals(OfficialClientBook(), OfficialClientBook.fromJson("not json"))
        // What a version before kept is read without what is gone.
        assertEquals(OfficialClientBook(), OfficialClientBook.fromJson("""{"notices":{},"told":{"10":"a"}}"""))
    }

    @Test
    fun `two ends in a row set the client aside, until a new build or a new choice`() {
        val once = OfficialClientBook().endedEarly(10, "a")
        assertFalse(once.setAside(10, "a"))
        // A run that went on in between: not in a row.
        assertFalse(once.heldUp(10, "a").endedEarly(10, "a").setAside(10, "a"))
        val twice = once.endedEarly(10, "a")
        assertTrue(twice.setAside(10, "a"))
        assertFalse(twice.setAside(11, "a"))
        assertFalse(twice.setAside(10, "b"))
        assertTrue(twice.heldUp(10, "a").setAside(10, "a"))
        assertFalse(twice.chosenAgain(10).setAside(10, "a"))
    }

    @Test
    fun `a crash inside the client sets it aside at once, and the same crash counts once`() {
        val crashed = OfficialClientBook().crashed(10, "a", 5_000)
        assertTrue(crashed.setAside(10, "a"))
        // The system hands the same trace over at the next run, after the player chose the option again.
        assertFalse(crashed.chosenAgain(10).crashed(10, "a", 5_000).setAside(10, "a"))
        assertTrue(crashed.chosenAgain(10).crashed(10, "a", 6_000).setAside(10, "a"))
    }

    @Test
    fun `only two early crashes in a row set the client aside, told by the next run`() {
        fun OfficialClientBook.run(pid: Int, lived: Long, crashed: Boolean, since: Long = 0) =
            started(10, pid, 100_000, "a").previousExits(10, listOf(OfficialClientExit(pid, 100_000 + lived, crashed)), "a", since)
        // Killed by the system or from the menu: never held against the client.
        assertTrue(OfficialClientBook().run(1, 5_000, false).run(2, 5_000, false).strikes.isEmpty())
        val once = OfficialClientBook().run(1, 5_000, true)
        assertFalse(once.setAside(10, "a"))
        assertTrue(once.run(2, 5_000, true).setAside(10, "a"))
        // A run that went on in between: not in a row.
        assertFalse(once.run(2, 60_000, true).run(3, 5_000, true).setAside(10, "a"))
    }

    @Test
    fun `an exit of another process, of another build or from before an update is not counted`() {
        val started = OfficialClientBook().started(10, 7, 100_000, "a")
        val crash = listOf(OfficialClientExit(7, 101_000, true))
        assertEquals(started, started.previousExits(10, listOf(OfficialClientExit(8, 101_000, true), OfficialClientExit(7, 99_000, true)), "a", 0))
        assertTrue(started.previousExits(10, crash, "b", 0).strikes.isEmpty())
        assertTrue(started.previousExits(10, crash, "a", 102_000).strikes.isEmpty())
        assertFalse(OfficialClientBook().crashed(10, "b", 5_000, since = 6_000).setAside(10, "b"))
        // Closed by the game itself: nothing is left to look at, unless another process says so.
        assertEquals(started, started.forgetStart(10, 8))
        assertTrue(started.forgetStart(10, 7).starts.isEmpty())
        assertEquals(started, OfficialClientBook.fromJson(started.toJson()))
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
    fun `on by default, for the account the game was prepared for`() {
        assertTrue(OfficialSteamClient.allowed(GameSettings(), 5, 5))
        // Another account signed in since, a game whose account cannot be read, nobody signed in.
        assertFalse(OfficialSteamClient.allowed(GameSettings(), 6, 5))
        assertFalse(OfficialSteamClient.allowed(GameSettings(), 5, 0))
        assertFalse(OfficialSteamClient.allowed(GameSettings(), 0, 0))
        // Turned off stays off, whatever the console says.
        val off = GameSettings(officialClient = false)
        assertFalse(OfficialSteamClient.allowed(off, 5, 5))
        assertEquals(OfficialClientOff.TURNED_OFF, OfficialSteamClient.offBecause(off, 5, 5, 10, GameDefaultsList()))
    }

    @Test
    fun `the pause of the console can only take the client away, and leaves the choice as it is`() {
        fun list(text: String) = GameDefaultsList.fromRelay(text)!!
        fun why(list: GameDefaultsList, appId: Int = 10, setAside: Boolean = false) = OfficialSteamClient.offBecause(GameSettings(), 5, 5, appId, list, setAside)
        val everyGame = list("""{"v":1,"official_client":"off","games":{}}""")
        val oneGame = list("""{"v":1,"games":{"10":{"official_client":"off"}}}""")
        assertNull(why(GameDefaultsList()))
        assertEquals(OfficialClientOff.PAUSED, why(everyGame))
        assertEquals(OfficialClientOff.PAUSED, why(oneGame))
        assertNull(why(oneGame, appId = 11))
        assertEquals(OfficialClientOff.SET_ASIDE, why(GameDefaultsList(), setAside = true))
        assertEquals(OfficialClientOff.OTHER_ACCOUNT, OfficialSteamClient.offBecause(GameSettings(), 6, 5, 10, GameDefaultsList()))
        // A value that is not one pauses nothing and loses nothing of the list.
        assertFalse(list("""{"v":1,"official_client":{"x":1},"games":{"10":{"official_client":[1]}}}""").pausesOfficialClient(10))
    }
}
