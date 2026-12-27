package app.gameport.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoteTest {
    private val day1 = "2026-10-08"
    private val day2 = "2026-10-09"

    @Test
    fun `the message carries exactly the fields the relay accepts`() {
        val message = VoteMessage(1125240, Verdict.WORKS, "0.7.2", "quest", "0123456789abcdef0123456789abcdef")
        val json = Json.parseToJsonElement(message.toJson()).jsonObject
        assertEquals(setOf("v", "appId", "verdict", "app", "device", "voter"), json.keys)
        assertEquals(1, json.getValue("v").jsonPrimitive.int)
        assertEquals(1125240, json.getValue("appId").jsonPrimitive.int)
        assertEquals("works", json.getValue("verdict").jsonPrimitive.content)
        assertEquals("0.7.2", json.getValue("app").jsonPrimitive.content)
        assertEquals("quest", json.getValue("device").jsonPrimitive.content)
    }

    @Test
    fun `the plugin of the Steam Frame is said for a game that carries it, true when offered and false when not, and left out for the others`() {
        fun fields(plugin: Boolean?) = Json.parseToJsonElement(VoteMessage(2081470, Verdict.WORKS, "0.9.6", "pico", "0123456789abcdef0123456789abcdef", framePlugin = plugin).toJson()).jsonObject
        assertFalse(fields(null).containsKey("framePlugin"))
        assertEquals("true", fields(true).getValue("framePlugin").jsonPrimitive.content)
        assertEquals("false", fields(false).getValue("framePlugin").jsonPrimitive.content)
    }

    @Test
    fun `the context of the answer is said as the relay takes it, only what is known, and stays small`() {
        val voter = "0123456789abcdef0123456789abcdef"
        fun fields(context: VoteContext?) = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.9.6", "pico", voter, context = context).toJson()).jsonObject
        assertFalse(fields(null).containsKey("ctx"))
        assertFalse(fields(VoteContext()).containsKey("ctx"))
        val said = fields(VoteContext("10", 29, "5.13.8", 15012, true, 43264, 7936, 90, 3, -1, 312)).getValue("ctx").jsonObject
        assertEquals("10", said.getValue("os").jsonPrimitive.content)
        assertEquals(29, said.getValue("sdk").jsonPrimitive.int)
        assertEquals("5.13.8", said.getValue("osb").jsonPrimitive.content)
        assertEquals(15012, said.getValue("pat").jsonPrimitive.int)
        assertEquals("true", said.getValue("cur").jsonPrimitive.content)
        assertEquals(setOf("os", "sdk", "osb", "pat", "cur", "free", "ram", "hz", "cpu", "run"), said.keys)
        // A flag about a patch the game does not carry, and a value the relay would not take, are left out.
        val bare = fields(VoteContext("not a number", 0, "<b>", 0, true, -1)).keys
        assertTrue(bare.isEmpty() || !bare.contains("ctx"))
        // The arguments go first when the answer grows past what the relay takes, then the context, never the answer.
        val long = LaunchChoice("a".repeat(120), LaunchSource.PLAYER)
        val full = VoteMessage(1, Verdict.WORKS, "9".repeat(1_200), "pico", voter, launch = long, context = VoteContext("10", 29, "5.13.8", 15012, true, 43264, 7936, 90, 3, 3, 312)).toJson()
        assertTrue(full.toByteArray().size in 1_400..1536)
        assertFalse(full.contains("launch"))
        assertTrue(full.contains("\"ctx\""))
    }

    @Test
    fun `the largest answer fits what the relay takes, whatever the device says of itself`() {
        // Every field said, the numbers of the run as long as they can be, and a Discord name in letters of three bytes. The arguments and the context go when they do not fit.
        val any = Int.MAX_VALUE
        fun size(text: String, optional: Boolean = true): Int {
            val figures = RunFigures(text, any, text, "optimizer", any, any, any, any, any, any, any, any, any, any, any, any, any, any, any, any, sharpening = "stopped", sharpenArea = 100, spaceWarp = true)
            return VoteMessage(
                2_000_000_000, Verdict.OFFLINE_ONLY, "999.999.999-alpha.99999", "samsung", "0123456789abcdef0123456789abcdef", gameBuild = "g".repeat(32), offline = true, issues = Symptom.entries.map { it.code },
                model = text, codename = text, product = text, report = ReportStates.WAITING, discord = "\u3042".repeat(DiscordName.MAX_LENGTH), steadiness = Steadiness(any, any, 240, figures), framePlugin = false,
                steamOnline = linkedSetOf(SteamOnline.LOBBY, SteamOnline.SOCKETS, SteamOnline.P2P), engine = GameEngine(GameEngine.UNREAL, "9".repeat(24)), launch = LaunchChoice("x".repeat(LaunchOptions.MAX_LINE), LaunchSource.PLAYER).takeIf { optional },
                context = VoteContext("1".repeat(12), any, text, any, false, any, any, any, any, any, any).takeIf { optional },
            ).toJson().toByteArray().size
        }
        // What is never left out fits by itself, and what is optional never takes the answer past the limit.
        val longest = size("n".repeat(40), optional = false)
        assertTrue("$longest bytes", longest in 1300..1536)
        assertTrue(size("n".repeat(40)) in longest..1536)
        // A longer text, or one the relay would not keep, is left out: it never makes the answer larger.
        for (text in listOf("n".repeat(41), "n".repeat(5_000), "\u3042".repeat(40), "\"".repeat(40))) {
            assertTrue("${text.length}: ${size(text, optional = false)} bytes", size(text, optional = false) < longest)
            assertTrue("${text.length}: ${size(text)} bytes", size(text) <= 1536)
        }
    }

    @Test
    fun `the engine of the game is said when known, with its version when the relay would keep it`() {
        fun said(engine: GameEngine?) = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.12.0", "quest", "0123456789abcdef0123456789abcdef", engine = engine).toJson()).jsonObject["engine"]?.toString()
        assertEquals("""{"name":"unity","version":"6000.2.13f1"}""", said(GameEngine("unity", "6000.2.13f1")))
        assertEquals("""{"name":"unreal","version":"5.8.4"}""", said(GameEngine("unreal", "5.8.4")))
        assertEquals("""{"name":"godot"}""", said(GameEngine("godot")))
        for (version in listOf("", "9".repeat(25), "5.8 4", "5\"8", "\u3042")) assertEquals("""{"name":"web"}""", said(GameEngine("web", version)))
        assertNull(said(null))
        assertNull(said(GameEngine("another", "1.0")))
    }

    @Test
    fun `the engine stays with the record of a run and with its answer, and a record made before it is still read`() {
        val run = RunChoices(7, "a.game", 10, 1_000, engine = GameEngine("unity", "6000.2.13f1"))
        assertEquals(run, RunChoicesBook.fromJson(RunChoicesBook(listOf(run)).toJson()).of(10))
        val book = VerdictBook().answered(7, Verdict.WORKS, "0.12.0", "2026-12-27", send = true, run = run)
        assertEquals(run.engine, VerdictBook.fromJson(book.toJson()).unsent().single().run?.engine)
        assertNull(RunChoicesBook.fromJson("""{"runs":[{"appId":7,"packageName":"a.game","pid":10,"at":1000}]}""").of(10)!!.engine)
    }

    @Test
    fun `a text of the device goes as the relay keeps it, or not at all`() {
        fun said(text: String) = Json.parseToJsonElement(
            VoteMessage(1, Verdict.WORKS, "0.12.0", "pico", "0123456789abcdef0123456789abcdef", model = text, codename = text, product = text, steadiness = Steadiness(600, 500, 90, RunFigures(soc = text, osBuild = text))).toJson(),
        ).jsonObject.let { json -> listOf("model", "codename", "product").map { json[it] } + listOf("soc", "osBuild").map { json.getValue("run").jsonObject[it] } }.map { it?.jsonPrimitive?.content }
        for (kept in listOf("PICO 4 Enterprise", "SM-I610", "Snapdragon XR2+ (Gen 2)", "n".repeat(40))) assertEquals(List(5) { kept }, said(" $kept "))
        for (dropped in listOf("", " ", "n".repeat(41), "a\"b", "\u3042")) assertEquals(List(5) { null }, said(dropped))
    }

    @Test
    fun `the length of a run is kept when it ends, from its first sign of life to its last`() {
        val seen = VerdictBook().seen(7, 1_000_000).seen(7, 1_000_000 + 312_000, paused = true)
        assertEquals(1_000_000L, seen.openRuns.getValue(7).since)
        val ended = seen.runEnded(7)
        assertEquals(312, ended.lastRunSeconds[7])
        assertTrue(7 !in ended.openRuns)
        // Ended twice, or without a sign of life, changes nothing; a run too short to count forgets the earlier length.
        assertEquals(ended, ended.runEnded(7))
        assertEquals(ended, ended.runEnded(8))
        assertNull(ended.seen(7, 5_000_000).runEnded(7).lastRunSeconds[7])
    }

    @Test
    fun `the arguments of the run are said when known, even empty, and left out when not known or not fit to send`() {
        fun fields(launch: LaunchChoice?) = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.9.6", "quest", "0123456789abcdef0123456789abcdef", launch = launch).toJson()).jsonObject
        val sent = fields(LaunchChoice("-vrmode oculus", LaunchSource.LIST)).getValue("launch").jsonObject
        assertEquals("-vrmode oculus", sent.getValue("args").jsonPrimitive.content)
        assertEquals("list", sent.getValue("source").jsonPrimitive.content)
        val none = fields(LaunchChoice("", LaunchSource.NONE)).getValue("launch").jsonObject
        assertEquals("", none.getValue("args").jsonPrimitive.content)
        assertEquals("none", none.getValue("source").jsonPrimitive.content)
        assertFalse(fields(null).containsKey("launch"))
        assertFalse(fields(LaunchChoice("-cp \"x\"", LaunchSource.STEAM)).containsKey("launch"))
        assertFalse(fields(LaunchChoice("x".repeat(121), LaunchSource.PLAYER)).containsKey("launch"))
        assertFalse(fields(LaunchChoice("-vr", LaunchSource.NONE)).containsKey("launch"))
    }

    @Test
    fun `the arguments are left out of an answer they would make too large for the relay`() {
        val launch = LaunchChoice("x".repeat(120), LaunchSource.PLAYER)
        fun message(padding: Int) = VoteMessage(1, Verdict.WORKS, "9".repeat(padding), "quest", "0123456789abcdef0123456789abcdef", model = "Quest 3", launch = launch)
        val overhead = message(1).toJson().toByteArray().size - 1
        val fits = message(1536 - overhead).toJson()
        assertEquals(1536, fits.toByteArray().size)
        assertTrue("\"launch\"" in fits)
        val over = message(1537 - overhead).toJson()
        assertFalse("\"launch\"" in over)
        assertTrue("\"model\"" in over)
    }

    @Test
    fun `the arguments are kept as they were when the player answered, through what is added to the answer later`() {
        val launch = LaunchChoice("-xr", LaunchSource.PLAYER)
        val book = VerdictBook().answered(1, Verdict.FAILS, "0.9.6", day1, send = true, holdForReport = true, launch = launch)
        val after = VerdictBook.fromJson(book.toJson()).reportStated(1, ReportStates.SENT, send = true).withIssues(1, setOf(Symptom.CLOSES), send = true)
        assertEquals(launch, after.unsent().single().launch)
        assertEquals(launch, VerdictBook().reportedProblem(2, "0.9.6", day1, send = true, launch = launch).unsent().single().launch)
        assertEquals(launch, VerdictBook().reportedWorking(3, "0.9.6", day1, send = true, launch = launch).unsent().single().launch)
        assertNull(VerdictBook().answered(4, Verdict.WORKS, "0.9.6", day1, send = true).unsent().single().launch)
    }

    @Test
    fun `the model and the codename are sent when the device has them, trimmed, and left out when empty or blank`() {
        val with = VoteMessage(1, Verdict.FAILS, "0.9.0", "quest", "0123456789abcdef0123456789abcdef", model = " Quest 3 ", codename = "eureka")
        val json = Json.parseToJsonElement(with.toJson()).jsonObject
        assertEquals("Quest 3", json.getValue("model").jsonPrimitive.content)
        assertEquals("eureka", json.getValue("codename").jsonPrimitive.content)
        val without = Json.parseToJsonElement(VoteMessage(1, Verdict.FAILS, "0.9.0", "phone", "0123456789abcdef0123456789abcdef", model = "  ").toJson()).jsonObject
        assertEquals(setOf("v", "appId", "verdict", "app", "device", "voter"), without.keys)
    }

    @Test
    fun `the product is sent with any answer when the device has one`() {
        for (verdict in Verdict.entries) {
            val json = Json.parseToJsonElement(VoteMessage(1, verdict, "0.11.1", "pico", "0123456789abcdef0123456789abcdef", model = "A8E40", product = " PICO 4 Enterprise ").toJson()).jsonObject
            assertEquals("PICO 4 Enterprise", json.getValue("product").jsonPrimitive.content)
        }
    }

    @Test
    fun `the game build is sent only when there is one`() {
        val with = VoteMessage(1, Verdict.FAILS, "0.7.2", "pico", "0123456789abcdef0123456789abcdef", "b-1.2")
        assertEquals("b-1.2", Json.parseToJsonElement(with.toJson()).jsonObject.getValue("game").jsonPrimitive.content)
        assertEquals("fails", Json.parseToJsonElement(with.toJson()).jsonObject.getValue("verdict").jsonPrimitive.content)
    }

    @Test
    fun `a game build the relay would refuse is left out, so it never costs the answer`() {
        fun sent(build: String?) = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.9.4", "quest", "0123456789abcdef0123456789abcdef", build).toJson()).jsonObject
        assertEquals("1.1.87759", sent(" 1.1.87759 ").getValue("game").jsonPrimitive.content)
        assertFalse(sent("1.1 beta").containsKey("game"))
        assertFalse(sent("x".repeat(33)).containsKey("game"))
        assertFalse(sent("").containsKey("game"))
        assertFalse(sent(null).containsKey("game"))
    }

    @Test
    fun `how steadily a run went goes with the answer only when there was enough play`() {
        fun sent(steady: Steadiness?) = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.9.4", "quest", "0123456789abcdef0123456789abcdef", steadiness = steady).toJson()).jsonObject
        val perf = sent(Steadiness(seconds = 240, held = 200, target = 72)).getValue("perf").jsonObject
        assertEquals(240, perf.getValue("seconds").jsonPrimitive.content.toInt())
        assertEquals(200, perf.getValue("held").jsonPrimitive.content.toInt())
        assertEquals(72, perf.getValue("target").jsonPrimitive.content.toInt())
        // Under three minutes, or numbers that do not fit together, are left out: the relay would refuse them.
        assertFalse(sent(Steadiness(seconds = 179, held = 100, target = 72)).containsKey("perf"))
        assertFalse(sent(Steadiness(seconds = 240, held = 241, target = 72)).containsKey("perf"))
        assertFalse(sent(Steadiness(seconds = 240, held = 200, target = 10)).containsKey("perf"))
        assertFalse(sent(null).containsKey("perf"))
    }

    @Test
    fun `the figures of a run go with the answer, only what is known, and only with a usable steadiness`() {
        fun sent(steady: Steadiness?) = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.9.6", "pico", "0123456789abcdef0123456789abcdef", steadiness = steady).toJson()).jsonObject
        val stats = RunStats(1920, 1920, 2688, 2688, 72, 66, 300, 72, 0, 3100, 900, 12, 400, givenWidth = 2688, givenHeight = 2688)
        val nothing = RunChoices(1, "a.b", 10, 1_000)
        val figures = RunFigures.of(stats, nothing.copy(sizePercent = 140, sizeWidth = 2688, sizeHeight = 2688), soc = "SM8550", ramMb = 11800, osBuild = "TQ3A.230901.001", runSeconds = 400)
        val run = sent(Steadiness(400, 380, 72, figures)).getValue("run").jsonObject
        assertEquals("custom", run.getValue("sizeMode").jsonPrimitive.content)
        assertEquals(140, run.getValue("sizePercent").jsonPrimitive.content.toInt())
        assertEquals(2688, run.getValue("drawnW").jsonPrimitive.content.toInt())
        assertEquals(1920, run.getValue("recommendedH").jsonPrimitive.content.toInt())
        assertEquals("SM8550", run.getValue("soc").jsonPrimitive.content)
        assertEquals(12, run.getValue("startupS").jsonPrimitive.content.toInt())
        // The default sends no size and no given image; an unknown chip or a run without frame rate leaves them out.
        val own = RunFigures.of(stats.copy(givenWidth = 0, givenHeight = 0, fpsSamples = 0), nothing, soc = "", ramMb = 0, osBuild = "", runSeconds = 400)
        val plain = sent(Steadiness(400, 380, 72, own)).getValue("run").jsonObject
        assertEquals("default", plain.getValue("sizeMode").jsonPrimitive.content)
        // A size forced by a tool of the device is said so, and the player's own percentage, which did not apply, is not.
        val forced = RunFigures.of(stats.copy(givenWidth = 0, givenHeight = 0), nothing.copy(optimized = true), soc = "", ramMb = 0, osBuild = "", runSeconds = 400)
        assertEquals("optimizer", forced.sizeMode)
        assertEquals(0, forced.sizePercent)
        for (key in listOf("sizePercent", "givenW", "givenH", "soc", "osBuild", "ramMb", "slowestStretch")) assertFalse(key, plain.containsKey(key))
        // Space warp is said only when the game uses it, and the frame rate stays the one handed over.
        assertFalse(run.containsKey("spaceWarp"))
        val warped = sent(Steadiness(400, 380, 72, RunFigures.of(stats.copy(spaceWarp = 1), nothing, soc = "", ramMb = 0, osBuild = "", runSeconds = 400))).getValue("run").jsonObject
        assertEquals(1, warped.getValue("spaceWarp").jsonPrimitive.content.toInt())
        assertEquals(72, warped.getValue("fpsMedian").jsonPrimitive.content.toInt())
        // No figures, or a steadiness too short to be sent: no block.
        assertFalse(sent(Steadiness(400, 380, 72)).containsKey("run"))
        assertFalse(sent(Steadiness(100, 90, 72, figures)).containsKey("run"))
    }

    @Test
    fun `an answer keeps the steadiness the player agreed to send, and only a usable one`() {
        val book = VerdictBook().answered(7, Verdict.WORKS, "0.9.4", "2026-11-07", send = true, steadiness = Steadiness(300, 250, 72))
        assertEquals(Steadiness(300, 250, 72), book.unsent().single().steadiness)
        assertEquals(83, book.unsent().single().steadiness?.percent)
        assertNull(VerdictBook().answered(7, Verdict.WORKS, "0.9.4", "2026-11-07", send = true, steadiness = Steadiness(100, 90, 72)).unsent().single().steadiness)
        assertNull(VerdictBook().answered(7, Verdict.WORKS, "0.9.4", "2026-11-07", send = true).unsent().single().steadiness)
    }

    @Test
    fun `steadiness is written as three numbers and read back`() {
        assertEquals(Steadiness(300, 250, 72), Steadiness.parse(Steadiness(300, 250, 72).write()))
        assertNull(Steadiness.parse(null))
        assertNull(Steadiness.parse("300 250"))
        assertNull(Steadiness.parse("a b c"))
    }

    @Test
    fun `the device is told in the few words the relay knows`() {
        assertEquals("quest", VoteDevice.of("meta", tablet = false, "Oculus"))
        assertEquals("pico", VoteDevice.of("pico", tablet = false, "Pico"))
        assertEquals("other", VoteDevice.of("openxr", tablet = false, "htc"))
        assertEquals("samsung", VoteDevice.of("openxr", tablet = false, "samsung"))
        assertEquals("samsung", VoteDevice.of("openxr", tablet = true, "Samsung"))
        assertEquals("tablet", VoteDevice.of(null, tablet = true, "samsung"))
        assertEquals("phone", VoteDevice.of(null, tablet = false, "samsung"))
    }

    @Test
    fun `a game is asked about the first time it closes`() {
        assertTrue(VerdictBook().shouldAsk(1, "0.7.2", day1))
        assertEquals(setOf(1), VerdictBook().closed(1, "0.7.2", day1).pending)
    }

    @Test
    fun `an answer is not asked again for the same version, the same day or later`() {
        val book = VerdictBook().answered(1, Verdict.WORKS, "0.7.2", day1, send = true)
        assertFalse(book.shouldAsk(1, "0.7.2", day1))
        assertFalse(book.shouldAsk(1, "0.7.2", day2))
        assertTrue(book.closed(1, "0.7.2", day2).pending.isEmpty())
    }

    @Test
    fun `a new version of GamePort asks again`() {
        val book = VerdictBook().answered(1, Verdict.WORKS, "0.7.2", day1, send = true)
        assertTrue(book.shouldAsk(1, "0.7.3", day1))
    }

    @Test
    fun `after it did not work the game is asked about once a day`() {
        val book = VerdictBook().answered(1, Verdict.FAILS, "0.7.2", day1, send = true)
        assertFalse(book.shouldAsk(1, "0.7.2", day1))
        assertTrue(book.shouldAsk(1, "0.7.2", day2))
    }

    @Test
    fun `not now means later, so the question is not asked again the same day but comes back the next one`() {
        val book = VerdictBook().closed(1, "0.7.2", day1).dismissed(1, "0.7.2", day1)
        assertTrue(book.pending.isEmpty())
        assertFalse(book.shouldAsk(1, "0.7.2", day1))
        assertTrue(book.closed(1, "0.7.2", day1).pending.isEmpty())
        assertNull(book.games.getValue(1).verdict)
        assertTrue(book.shouldAsk(1, "0.7.2", day2))
        assertTrue(book.shouldAsk(1, "0.7.3", day1))
    }

    @Test
    fun `a test build asks at every end of a run, whatever was answered`() {
        val answered = VerdictBook().answered(1, Verdict.WORKS, "0.7.2", day1, send = true)
        assertTrue(answered.closed(1, "0.7.2", day1).pending.isEmpty())
        assertEquals(setOf(1), answered.closed(1, "0.7.2", day1, always = true).pending)
    }

    @Test
    fun `dismissing keeps the last answer`() {
        val book = VerdictBook().answered(1, Verdict.FAILS, "0.7.2", day1, send = true).dismissed(1, "0.7.3", day2)
        assertEquals("fails", book.games.getValue(1).verdict)
        assertEquals("0.7.3", book.games.getValue(1).askedFor)
    }

    @Test
    fun `an answer waits to be sent, and is marked once the relay has it`() {
        val book = VerdictBook().answered(1, Verdict.WORKS, "0.7.2", day1, send = true)
        assertEquals(listOf(Answer(1, Verdict.WORKS, false)), book.unsent())
        assertTrue(book.sent(1, Verdict.WORKS).unsent().isEmpty())
    }

    @Test
    fun `an answer changed while it was being sent is not marked as sent`() {
        val first = VerdictBook().answered(1, Verdict.WORKS, "0.7.2", day1, send = true)
        val changed = first.answered(1, Verdict.FAILS, "0.7.2", day1, send = true)
        assertEquals(listOf(Answer(1, Verdict.FAILS, false)), changed.sent(1, Verdict.WORKS).unsent())
    }

    @Test
    fun `an answer that waits for its report is not sent until the state of the report is known, and then goes with it`() {
        val held = VerdictBook().answered(1, Verdict.FAILS, "0.9.1", day1, send = true, holdForReport = true)
        assertTrue(held.games.getValue(1).holding)
        assertTrue(held.unsent().isEmpty())
        val stated = held.reportStated(1, ReportStates.SENT, send = true)
        assertEquals(listOf(Answer(1, Verdict.FAILS, false, report = ReportStates.SENT)), stated.unsent())
        assertFalse(stated.games.getValue(1).holding)
    }

    @Test
    fun `the state of the report goes again with the answer when it changes, and is not sent twice when it does not`() {
        val sent = VerdictBook().answered(1, Verdict.FAILS, "0.9.1", day1, send = true, holdForReport = true)
            .reportStated(1, ReportStates.WAITING, send = true).sent(1, Verdict.FAILS)
        assertTrue(sent.unsent().isEmpty())
        assertTrue(sent.reportStated(1, ReportStates.WAITING, send = true).unsent().isEmpty())
        assertEquals(listOf(Answer(1, Verdict.FAILS, false, report = ReportStates.SENT)), sent.reportStated(1, ReportStates.SENT, send = true).unsent())
    }

    @Test
    fun `a game that works but not its controls waits for its report, and is let go once the report has been dealt with, without the state of it`() {
        val held = VerdictBook().answered(1, Verdict.WORKS, "0.9.5", day1, send = true, holdForReport = true, noControls = true)
        assertTrue(held.games.getValue(1).holding)
        assertTrue(held.unsent().isEmpty())
        val let = held.reportStated(1, ReportStates.SENT, send = true)
        assertFalse(let.games.getValue(1).holding)
        assertNull(let.games.getValue(1).report)
        assertEquals(listOf(Answer(1, Verdict.WORKS, false, issues = listOf(Symptom.NO_CONTROLS.code))), let.unsent())
        // Said again, or with no state at all (the report could not be made), nothing more changes and the answer is let go all the same.
        assertEquals(let, let.reportStated(1, ReportStates.SENT, send = true))
        assertFalse(held.reportStated(1, null, send = true).games.getValue(1).holding)
    }

    @Test
    fun `a state the relay does not know is never kept, and one for an answer that worked, or a game without an answer, changes nothing`() {
        val book = VerdictBook().answered(1, Verdict.FAILS, "0.9.1", day1, send = true, holdForReport = true)
        assertNull(book.reportStated(1, "lost", send = true).games.getValue(1).report)
        assertFalse(book.reportStated(1, "lost", send = true).games.getValue(1).holding)
        val worked = VerdictBook().answered(2, Verdict.WORKS, "0.9.1", day1, send = true).sent(2, Verdict.WORKS)
        assertEquals(worked, worked.reportStated(2, ReportStates.SENT, send = true))
        assertEquals(worked, worked.reportStated(9, ReportStates.SENT, send = true))
    }

    @Test
    fun `answers that waited for a report of an earlier run are let go with no state`() {
        val book = VerdictBook().answered(1, Verdict.FAILS, "0.9.1", day1, send = true, holdForReport = true)
        assertTrue(book.unsent().isEmpty())
        assertEquals(listOf(Answer(1, Verdict.FAILS, false)), book.releaseHolds().unsent())
        assertEquals(book.releaseHolds(), book.releaseHolds().releaseHolds())
    }

    @Test
    fun `nothing is held, or queued, when the player does not share, and the state changes nothing then`() {
        val book = VerdictBook().answered(1, Verdict.FAILS, "0.9.1", day1, send = false, holdForReport = true)
        assertFalse(book.games.getValue(1).holding)
        assertTrue(book.reportStated(1, ReportStates.NONE, send = false).unsent().isEmpty())
    }

    @Test
    fun `the report goes in the message only when it is a word the relay knows`() {
        val voter = "0123456789abcdef0123456789abcdef"
        for (state in ReportStates.ALL) {
            val json = Json.parseToJsonElement(VoteMessage(1, Verdict.FAILS, "0.9.1", "pico", voter, report = state).toJson()).jsonObject
            assertEquals(state, json.getValue("report").jsonPrimitive.content)
        }
        for (bad in listOf(null, "lost", "")) {
            assertFalse(Json.parseToJsonElement(VoteMessage(1, Verdict.FAILS, "0.9.1", "pico", voter, report = bad).toJson()).jsonObject.containsKey("report"))
        }
    }

    @Test
    fun `an old book without the report is still read`() {
        val old = """{"games":{"1":{"verdict":"fails","askedFor":"0.9.0","askedDay":"2026-10-08","sent":false}}}"""
        val book = VerdictBook.fromJson(old)
        assertEquals(listOf(Answer(1, Verdict.FAILS, false)), book.unsent())
        assertFalse(book.games.getValue(1).holding)
    }

    @Test
    fun `an answer is kept on the device and never queued when the player does not share`() {
        val book = VerdictBook().answered(1, Verdict.WORKS, "0.7.2", day1, send = false)
        assertTrue(book.unsent().isEmpty())
        assertEquals("works", book.games.getValue(1).verdict)
    }

    @Test
    fun `the book survives being written and read, and an unreadable one is empty`() {
        val book = VerdictBook().closed(2, "0.7.2", day1).answered(1, Verdict.FAILS, "0.7.2", day1, send = true)
        assertEquals(book, VerdictBook.fromJson(book.toJson()))
        assertEquals(VerdictBook(), VerdictBook.fromJson("not json"))
        assertEquals(VerdictBook(), VerdictBook.fromJson(null))
    }

    @Test
    fun `the offline mode is told only for an answer that says it worked, after a run that proves it`() {
        val proven = VerdictBook().closed(1, "0.7.2", day1, offlineRun = true)
        assertEquals(setOf(1), proven.offlineRuns)
        assertEquals(listOf(Answer(1, Verdict.WORKS, true)), proven.answered(1, Verdict.WORKS, "0.7.2", day1, send = true).unsent())
        assertEquals(listOf(Answer(1, Verdict.FAILS, false)), proven.answered(1, Verdict.FAILS, "0.7.2", day1, send = true).unsent())
    }

    @Test
    fun `a run that does not prove the offline mode removes an earlier proof`() {
        val book = VerdictBook().closed(1, "0.7.2", day1, offlineRun = true).dismissed(1, "0.7.2", day1).closed(1, "0.7.3", day2, offlineRun = false)
        assertTrue(book.offlineRuns.isEmpty())
        assertEquals(listOf(Answer(1, Verdict.WORKS, false)), book.answered(1, Verdict.WORKS, "0.7.3", day2, send = true).unsent())
    }

    @Test
    fun `the proof is used once`() {
        val book = VerdictBook().closed(1, "0.7.2", day1, offlineRun = true).answered(1, Verdict.WORKS, "0.7.2", day1, send = true)
        assertTrue(book.offlineRuns.isEmpty())
    }

    @Test
    fun `the answer offline only is sent as such, and never carries the offline flag`() {
        val message = VoteMessage(1, Verdict.OFFLINE_ONLY, "0.7.2", "quest", "0123456789abcdef0123456789abcdef")
        assertEquals("offline_only", Json.parseToJsonElement(message.toJson()).jsonObject.getValue("verdict").jsonPrimitive.content)
        assertEquals(Verdict.OFFLINE_ONLY, Verdict.fromWire("offline_only"))
        val proven = VerdictBook().closed(1, "0.7.2", day1, offlineRun = true).answered(1, Verdict.OFFLINE_ONLY, "0.7.2", day1, send = true)
        assertEquals(listOf(Answer(1, Verdict.OFFLINE_ONLY, false)), proven.unsent())
        assertFalse(proven.shouldAsk(1, "0.7.2", day2))
    }

    @Test
    fun `the offline flag goes in the message only when it is true`() {
        val without = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.7.2", "quest", "0123456789abcdef0123456789abcdef").toJson()).jsonObject
        assertFalse("offline" in without.keys)
        val with = Json.parseToJsonElement(VoteMessage(1, Verdict.WORKS, "0.7.2", "quest", "0123456789abcdef0123456789abcdef", offline = true).toJson()).jsonObject
        assertEquals("true", with.getValue("offline").jsonPrimitive.content)
    }

    @Test
    fun `only a chosen offline mode on a device with a network and without a window about another device is a proof`() {
        assertTrue(OfflineEvidence.qualifies(SteamConnection.OFFLINE_MODE, networkAvailable = true, otherDeviceAsked = false))
        assertFalse(OfflineEvidence.qualifies(SteamConnection.OFFLINE_MODE, networkAvailable = false, otherDeviceAsked = false))
        assertFalse(OfflineEvidence.qualifies(SteamConnection.OFFLINE_MODE, networkAvailable = true, otherDeviceAsked = true))
        for (connection in listOf(SteamConnection.ONLINE, SteamConnection.CONNECTING, SteamConnection.UNREACHABLE)) {
            assertFalse("$connection", OfflineEvidence.qualifies(connection, networkAvailable = true, otherDeviceAsked = false))
        }
    }

    @Test
    fun `a game back on screen no longer waits to be asked about`() {
        val book = VerdictBook().closed(1, "0.7.2", day1).closed(2, "0.7.2", day1)
        assertEquals(setOf(2), book.resumed(1).pending)
        assertEquals(book, book.resumed(3))
    }

    @Test
    fun `the same end told twice in a short time is dealt with once`() {
        val ends = RecentEvents(windowMs = 90_000)
        assertTrue(ends.firstWithin("a.b", now = 1_000))
        assertFalse(ends.firstWithin("a.b", now = 30_000))
        assertFalse(ends.firstWithin("a.b", now = 90_999)) // the second try did not renew the window: it counts from the first
        assertTrue(ends.firstWithin("a.b", now = 91_000))
    }

    @Test
    fun `the ends of two games are told apart`() {
        val ends = RecentEvents(windowMs = 90_000)
        assertTrue(ends.firstWithin("a.b", now = 1_000))
        assertTrue(ends.firstWithin("c.d", now = 2_000))
    }

    @Test
    fun `a game seen alive is followed, and is over once its last sign is old enough`() {
        val book = VerdictBook().seen(1, at = 1_000)
        assertTrue(book.staleRuns(now = 1_000 + VerdictBook.ALIVE_STALE_MS).isEmpty())
        assertEquals(listOf(1), book.staleRuns(now = 1_001 + VerdictBook.ALIVE_STALE_MS))
    }

    @Test
    fun `a game that left the screen is over sooner`() {
        val book = VerdictBook().seen(1, at = 1_000, paused = true)
        assertTrue(book.staleRuns(now = 1_000 + VerdictBook.PAUSED_STALE_MS).isEmpty())
        assertEquals(listOf(1), book.staleRuns(now = 1_001 + VerdictBook.PAUSED_STALE_MS))
    }

    @Test
    fun `a new sign of life renews the run, and a run ended is no longer followed`() {
        val renewed = VerdictBook().seen(1, at = 1_000).seen(1, at = 200_000)
        assertTrue(renewed.staleRuns(now = 300_000).isEmpty())
        assertTrue(renewed.runEnded(1).openRuns.isEmpty())
        assertEquals(renewed, renewed.runEnded(2))
    }

    @Test
    fun `the runs of several games are told apart`() {
        val book = VerdictBook().seen(1, at = 0).seen(2, at = 200_000)
        assertEquals(listOf(1), book.staleRuns(now = 200_001))
    }

    @Test
    fun `the runs survive being written and read, even a day later`() {
        val book = VerdictBook().seen(1, at = 1_791_498_512_481, paused = true)
        val back = VerdictBook.fromJson(book.toJson())
        assertEquals(book, back)
        assertEquals(listOf(1), back.staleRuns(now = 1_791_498_512_481 + 86_400_000))
    }

    @Test
    fun `an old book without runs is still read`() {
        val old = """{"games":{"1":{"verdict":"works","askedFor":"0.7.1","askedDay":"2026-10-08"}},"pending":[2]}"""
        val book = VerdictBook.fromJson(old)
        assertEquals(setOf(2), book.pending)
        assertTrue(book.openRuns.isEmpty())
    }

    @Test
    fun `what was ticked goes with a failing answer and sends it again`() {
        val answered = VerdictBook().answered(1, Verdict.FAILS, "0.9.0", "2026-10-26", send = true).sent(1, Verdict.FAILS)
        assertTrue(answered.unsent().isEmpty())
        val ticked = answered.withIssues(1, setOf(Symptom.NO_SOUND, Symptom.NO_IMAGE), send = true)
        val again = ticked.unsent().single()
        assertEquals(listOf("no_image", "no_sound"), again.issues)
        // The same ticks again change nothing; and the vote that went is not sent a third time.
        assertEquals(ticked, ticked.withIssues(1, setOf(Symptom.NO_IMAGE, Symptom.NO_SOUND), send = true))
    }

    @Test
    fun `nothing is kept for an answer that worked, or for a game that was not answered`() {
        val worked = VerdictBook().answered(1, Verdict.WORKS, "0.9.0", "2026-10-26", send = true)
        assertEquals(worked, worked.withIssues(1, setOf(Symptom.SLOW), send = true))
        assertEquals(VerdictBook(), VerdictBook().withIssues(9, setOf(Symptom.SLOW), send = true))
    }

    @Test
    fun `a new answer starts without the ticks of the one before`() {
        val first = VerdictBook().answered(1, Verdict.FAILS, "0.9.0", "d", send = true).withIssues(1, setOf(Symptom.CLOSES), send = true)
        assertTrue(first.answered(1, Verdict.OFFLINE_ONLY, "0.9.0", "d", send = true).unsent().single().issues.isEmpty())
    }

    @Test
    fun `the message carries the ticks only when there are some`() {
        val base = VoteMessage(1, Verdict.FAILS, "0.9.0", "pico", "v".repeat(32))
        assertTrue(!base.toJson().contains("issues"))
        assertTrue(base.copy(issues = listOf("no_sound", "slow")).toJson().contains("\"issues\":[\"no_sound\",\"slow\"]"))
    }

    @Test
    fun `a problem reported by hand counts as it did not work, for a game with no answer or one that worked`() {
        val none = VerdictBook().reportedProblem(7, "0.9.0", day1, send = true)
        assertEquals(Verdict.FAILS.wire, none.games[7]?.verdict)
        assertEquals(listOf(Answer(7, Verdict.FAILS, false)), none.unsent())
        val worked = VerdictBook().answered(7, Verdict.WORKS, "0.8.0", day1, send = true).sent(7, Verdict.WORKS).reportedProblem(7, "0.9.0", day2, send = true)
        assertEquals(Verdict.FAILS.wire, worked.games[7]?.verdict)
        assertEquals(false, worked.games[7]?.sent)
    }

    @Test
    fun `a problem reported by hand leaves an answer that already says it did not work, or works only offline`() {
        val failed = VerdictBook().answered(7, Verdict.FAILS, "0.8.0", day1, send = true).sent(7, Verdict.FAILS)
        assertEquals(failed, failed.reportedProblem(7, "0.9.0", day2, send = true))
        val offline = VerdictBook().answered(7, Verdict.OFFLINE_ONLY, "0.8.0", day1, send = true).sent(7, Verdict.OFFLINE_ONLY)
        assertEquals(offline, offline.reportedProblem(7, "0.9.0", day2, send = true))
    }

    @Test
    fun `a report sent for a game that works keeps the answer it worked, with its steadiness and the version it was asked for`() {
        val steady = Steadiness(seconds = 240, held = 200, target = 72)
        val worked = VerdictBook().answered(7, Verdict.WORKS, "0.8.0", day1, send = true, steadiness = steady).sent(7, Verdict.WORKS)
        val after = worked.reportedWorking(7, "0.9.0", day2, send = true)
        assertEquals(worked, after)
        assertEquals(steady, after.games[7]?.steadiness)
        assertEquals("0.8.0", after.games[7]?.askedFor)
        assertEquals(day1, after.games[7]?.askedDay)
        assertEquals(emptyList<Answer>(), after.unsent())
    }

    @Test
    fun `a report sent for a game that works keeps the controls code it had, and adds it when ticked`() {
        val noControls = VerdictBook().answered(7, Verdict.WORKS, "0.8.0", day1, send = true, noControls = true).sent(7, Verdict.WORKS)
        // The player sends a report again without ticking it: the code stays.
        val again = noControls.reportedWorking(7, "0.9.0", day2, send = true, noControls = false)
        assertEquals(listOf(Symptom.NO_CONTROLS.code), again.games[7]?.issues)
        assertEquals(noControls, again)
        // A game that worked without a code gets it when the report ticks it, and the answer goes again.
        val plain = VerdictBook().answered(7, Verdict.WORKS, "0.8.0", day1, send = true).sent(7, Verdict.WORKS)
        val ticked = plain.reportedWorking(7, "0.9.0", day2, send = true, noControls = true)
        assertEquals(Verdict.WORKS.wire, ticked.games[7]?.verdict)
        assertEquals(listOf(Symptom.NO_CONTROLS.code), ticked.games[7]?.issues)
        assertEquals(false, ticked.games[7]?.sent)
        assertEquals("0.8.0", ticked.games[7]?.askedFor)
    }

    @Test
    fun `a report sent for a game that works only offline keeps that answer`() {
        val offline = VerdictBook().answered(7, Verdict.OFFLINE_ONLY, "0.8.0", day1, send = true).sent(7, Verdict.OFFLINE_ONLY)
        assertEquals(offline, offline.reportedWorking(7, "0.9.0", day2, send = true, noControls = true))
    }

    @Test
    fun `a report sent for a game that works makes the answer it worked when there is none or it did not work`() {
        val none = VerdictBook().reportedWorking(7, "0.9.0", day1, send = true)
        assertEquals(Verdict.WORKS.wire, none.games[7]?.verdict)
        assertEquals(listOf(Answer(7, Verdict.WORKS, false)), none.unsent())
        val failed = VerdictBook().answered(7, Verdict.FAILS, "0.8.0", day1, send = true).sent(7, Verdict.FAILS)
        val worked = failed.reportedWorking(7, "0.9.0", day2, send = true, noControls = true)
        assertEquals(Verdict.WORKS.wire, worked.games[7]?.verdict)
        assertEquals(listOf(Symptom.NO_CONTROLS.code), worked.games[7]?.issues)
        assertEquals(false, worked.games[7]?.sent)
        // Not shared: the answer stays on the device.
        assertEquals(emptyList<Answer>(), VerdictBook().reportedWorking(7, "0.9.0", day1, send = false).unsent())
    }

    @Test
    fun `a problem reported by hand is kept on the device when the player does not share`() {
        val book = VerdictBook().reportedProblem(7, "0.9.0", day1, send = false)
        assertEquals(Verdict.FAILS.wire, book.games[7]?.verdict)
        assertEquals(emptyList<Answer>(), book.unsent())
    }

    @Test
    fun `an answer held for its report goes once, with what was ticked and what became of the report`() {
        var book = VerdictBook().answered(7, Verdict.FAILS, "0.9.2", "2026-11-03", send = true, holdForReport = true)
        // Nothing goes while the player says what went wrong: neither the answer, nor the answer again with what was ticked.
        assertTrue(book.unsent().isEmpty())
        book = book.withIssues(7, setOf(Symptom.NO_SOUND), send = true)
        assertTrue(book.unsent().isEmpty())
        // Once the report has gone, the answer leaves, one time, carrying both.
        book = book.reportStated(7, ReportStates.SENT, send = true)
        val answer = book.unsent().single()
        assertEquals(listOf("no_sound"), answer.issues)
        assertEquals(ReportStates.SENT, answer.report)
    }

    @Test
    fun `the Discord name goes with the answer when it is given, even empty, and not at all when nothing is said`() {
        val base = VoteMessage(1, Verdict.FAILS, "0.9.4", "quest", "0123456789abcdef0123456789abcdef")
        assertEquals(false, Json.parseToJsonElement(base.toJson()).jsonObject.containsKey("discord"))
        assertEquals("Some.Name", Json.parseToJsonElement(base.copy(discord = "  @Some.Name ").toJson()).jsonObject.getValue("discord").jsonPrimitive.content)
        assertEquals("", Json.parseToJsonElement(base.copy(discord = "").toJson()).jsonObject.getValue("discord").jsonPrimitive.content)
    }
    @Test
    fun `what is said more about the controls goes with their code and leaves with it`() {
        val works = VerdictBook().reportedWorking(7, "0.9.7", "2026-12-08", send = true, noControls = true, controls = setOf(Symptom.NO_CONTROLS, Symptom.CONTROLS_HANDS, Symptom.SLOW))
        assertEquals(listOf("no_controls", "controls_hands"), works.unsent().single().issues)
        assertEquals(emptySet<Symptom>(), Symptom.toggled(setOf(Symptom.NO_CONTROLS, Symptom.CONTROLS_BUTTON), Symptom.NO_CONTROLS))
    }

    @Test
    fun `a game known as incompatible is asked once for a version, and closing the window ends it`() {
        val first = VerdictBook().closed(7, "1.0", day1, incompatible = true)
        assertTrue(7 in first.pending)
        val closed = first.dismissed(7, "1.0", day1)
        // The ordinary question would come back the next day; this one does not, for the same version.
        assertTrue(closed.shouldAsk(7, "1.0", day2))
        assertFalse(closed.shouldAsk(7, "1.0", day2, incompatible = true))
        assertFalse(7 in closed.closed(7, "1.0", day2, incompatible = true).pending)
        // A new version of GamePort asks again.
        assertTrue(7 in closed.closed(7, "1.1", day2, incompatible = true).pending)
    }

    @Test
    fun `a question put aside is asked again at the end of the next run, even the same day`() {
        val asked = VerdictBook().closed(5, "1.0", day1)
        assertTrue(5 in asked.pending)
        val aside = asked.setAside(5)
        assertFalse(5 in aside.pending)
        assertNull(aside.games[5])
        assertTrue(5 in aside.closed(5, "1.0", day1).pending)
    }
}
