package app.gameport.core.sync

import app.gameport.core.device.DeviceProfile
import app.gameport.core.model.GameEngine
import app.gameport.core.model.RunChoices
import app.gameport.core.model.Verdict
import app.gameport.core.model.VerdictBook
import app.gameport.core.model.VoteMessage
import app.gameport.core.settings.GameVerdicts
import app.gameport.core.settings.LaunchRecords
import app.gameport.core.settings.RunRecords
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The real [ReportStore] and [VerdictSender] on real records: what a game asked of Steam reaches the record of its run, and from there the answer about that run. */
class SteamOnlineWiringTest {
    @get:Rule val temp = TemporaryFolder()

    private lateinit var runs: RunRecords
    private lateinit var store: ReportStore
    private lateinit var sender: VerdictSender

    @Before
    fun setUp() {
        val context = SavesWiringTest.FakeContext(temp.root)
        val launches = LaunchRecords(context)
        runs = RunRecords(context, launches)
        store = ReportStore(context, runs)
        sender = VerdictSender(context, GameVerdicts(context, launches, runs), DeviceProfile(context), runs)
    }

    @Test
    fun `the table a run hands over is kept with that run and as the file of the report, and with no other run`() {
        runs.started(RunChoices(APP, GAME, 10, 1_000))
        runs.started(RunChoices(APP, GAME, 11, 2_000))
        store.keepSteamCalls(GAME, 11, LOBBY)
        assertEquals(setOf("lobby"), runs.of(GAME, 11)?.steamOnline)
        assertEquals(emptySet<String>(), runs.of(GAME, 10)?.steamOnline)
        assertEquals(LOBBY, store.text(GAME, "steam-calls.txt"))
        // Nothing to say any more: the file goes, what was seen of the run stays.
        store.keepSteamCalls(GAME, 11, "")
        assertEquals("", store.text(GAME, "steam-calls.txt"))
        assertEquals(setOf("lobby"), runs.of(GAME, 11)?.steamOnline)
    }

    @Test
    fun `an answer goes with what its run showed since, not with what a later run shows`() {
        runs.started(RunChoices(APP, GAME, 10, 1_000))
        val answer = VerdictBook().answered(APP, Verdict.WORKS, "0.12.0", "2026-12-27", send = true, run = runs.of(GAME, 10)).unsent().single()
        fun said() = sender.messageOf(answer, VoteMessage(0, Verdict.WORKS, "0.12.0", "quest", "0123456789abcdef0123456789abcdef"), "0.12.0").steamOnline
        assertEquals(emptySet<String>(), said())
        runs.started(RunChoices(APP, GAME, 11, 2_000))
        store.keepSteamCalls(GAME, 11, LOBBY)
        assertEquals(emptySet<String>(), said())
        store.keepSteamCalls(GAME, 10, LOBBY)
        assertEquals(setOf("lobby"), said())
    }

    @Test
    fun `the engine read after the start is noted with its run, and an answer given before it goes with it`() {
        runs.started(RunChoices(APP, GAME, 10, 1_000))
        val answer = VerdictBook().answered(APP, Verdict.WORKS, "0.12.0", "2026-12-27", send = true, run = runs.of(GAME, 10)).unsent().single()
        fun said() = sender.messageOf(answer, VoteMessage(0, Verdict.WORKS, "0.12.0", "quest", "0123456789abcdef0123456789abcdef"), "0.12.0").engine
        noteEngine(runs, GAME, 10) { null }
        assertEquals(null, said())
        // A later run, of another version of the game, says nothing of this one.
        runs.started(RunChoices(APP, GAME, 11, 2_000))
        noteEngine(runs, GAME, 11) { GameEngine("unity", "6000.3.18f1") }
        assertEquals(null, said())
        noteEngine(runs, GAME, 10) { GameEngine("unity", "6000.2.13f1") }
        assertEquals(GameEngine("unity", "6000.2.13f1"), said())
        // The record of the run is gone when the answer leaves: what the answer kept is said.
        val later = answer.copy(run = runs.of(GAME, 10))
        runs.forget(GAME)
        assertEquals(GameEngine("unity", "6000.2.13f1"), sender.messageOf(later, VoteMessage(0, Verdict.WORKS, "0.12.0", "quest", "0123456789abcdef0123456789abcdef"), "0.12.0").engine)
    }

    @Test
    fun `at the end of a run, its engine is noted with its version, once, and only for the files it was played with`() {
        var asked = 0
        fun over(updated: Long?, version: String? = "6000.3.18f1") = noteEngineAtEnd(runs, APP, GAME, updated) { asked++; GameEngine("unity", version) }
        fun engine(pid: Int) = runs.of(GAME, pid)?.engine
        over(500) // no run is known
        runs.started(RunChoices(APP, GAME, 10, 1_000))
        noteEngine(runs, GAME, 10) { GameEngine("unity") }
        over(1_500) // updated since
        over(null) // no longer installed
        assertEquals(0, asked)
        over(500, version = null)
        assertEquals(GameEngine("unity"), engine(10))
        over(500)
        over(500)
        assertEquals(GameEngine("unity", "6000.3.18f1"), engine(10))
        assertEquals(2, asked)
        // Only the last run is over: the one before keeps what it has.
        runs.started(RunChoices(APP, GAME, 11, 2_000))
        over(500, version = "6000.6.0f1")
        assertEquals(listOf("6000.3.18f1", "6000.6.0f1"), listOf(10, 11).map { engine(it)?.version })
    }

    private companion object {
        const val APP = 7
        const val GAME = "a.game"
        const val LOBBY = "     12x  +   0.8 s  + 867.6 s  JoinLobby %llu\n"
    }
}
