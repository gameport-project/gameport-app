package app.gameport.core.sync

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import app.gameport.core.device.DeviceProfile
import app.gameport.core.install.GameEventLog
import app.gameport.core.model.Game
import app.gameport.core.model.Verdict
import app.gameport.core.settings.GameVerdicts
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/** What became of the technical report that goes with the answer "it did not work". */
enum class ReportStatus {
    /** The relay has it. */
    SENT,

    /** No connection, or the relay is busy: it is kept on the device and tried again the next time GamePort starts. */
    WAITING,

    /** Sending is off in Settings: nothing was sent. */
    OFF,

    /** The relay will never take it. */
    REFUSED,

    /** There is no report to send: the game is not installed, or the report is too large. */
    UNAVAILABLE,
}

/** How the making of the report that follows a negative answer ended. */
sealed interface PrepareResult {
    data object Ready : PrepareResult

    /** The game is not installed, or the report is too large. */
    data object Unavailable : PrepareResult

    data object TimedOut : PrepareResult

    /** [reason] names the error, for the player to pass on. */
    data class Failed(val reason: String) : PrepareResult
}

/** The word that tells the relay what became of the report (see [app.gameport.core.model.ReportStates]), or null when nothing is worth saying (sending is off: the answer does not go either). */
fun ReportStatus.state(): String? = when (this) {
    ReportStatus.SENT -> app.gameport.core.model.ReportStates.SENT
    ReportStatus.WAITING -> app.gameport.core.model.ReportStates.WAITING
    ReportStatus.REFUSED -> app.gameport.core.model.ReportStates.REFUSED
    ReportStatus.UNAVAILABLE -> app.gameport.core.model.ReportStates.NONE
    ReportStatus.OFF -> null
}

/** The facts that come with a report, never more: see the README of the relay. */
data class ReportMeta(
    val appId: Int,
    val appVersion: String,
    val device: String,
    val voter: String,
    /** The answer the player gave with the report ("fails" or "offline_only"), so the relay can tell it: the answer itself reaches the relay just after the report. */
    val answer: String? = null,
    /** The answer is "it works" and the player said the controls do not: the relay tells it so, not as a plain "works". */
    val noControls: Boolean = false,
)

/** Sends one report to the relay. */
fun interface ReportTransport {
    suspend fun post(meta: ReportMeta, zip: ByteArray, onProgress: (Long) -> Unit): Delivery
}

/**
 * Posts a zip to [url] and tells what became of it. [onProgress], when given, is told how many bytes went, as the body is written by pieces, so a bar can follow it. A refusal (the relay will
 * never take it) is told apart from a failure that may pass (no network, a relay that is busy).
 */
internal fun postZip(url: String, zip: ByteArray, readTimeoutMs: Int, onProgress: ((Long) -> Unit)? = null): Delivery {
    val connection = URL(url).openConnection() as HttpURLConnection
    return try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 20_000
        connection.readTimeout = readTimeoutMs
        connection.doOutput = true
        connection.setFixedLengthStreamingMode(zip.size)
        connection.setRequestProperty("Content-Type", "application/zip")
        // Writing has no time limit of its own: a connection that stops taking the file is cut, and the report waits for another try.
        StallGuard(STALL_MS) { connection.disconnect() }.use { guard ->
            connection.outputStream.use { out ->
                var at = 0
                while (at < zip.size) {
                    val piece = minOf(PIECE_BYTES, zip.size - at)
                    out.write(zip, at, piece)
                    at += piece
                    guard.moved()
                    onProgress?.invoke(at.toLong())
                }
            }
        }
        when (connection.responseCode) {
            HttpURLConnection.HTTP_NO_CONTENT -> Delivery.SENT
            HttpURLConnection.HTTP_BAD_REQUEST, HttpURLConnection.HTTP_ENTITY_TOO_LARGE -> Delivery.REFUSED
            else -> Delivery.LATER
        }
    } catch (e: Exception) {
        // A connection cut while it is written to can fail in other ways than an IOException.
        Delivery.LATER
    } finally {
        connection.disconnect()
    }
}

private const val PIECE_BYTES = 32 * 1024
private const val STALL_MS = 30_000L

internal fun urlEncode(text: String): String = URLEncoder.encode(text, "UTF-8")

/** The relay of the project (see its README). The reports go to the test route in a debug build, as the votes do. */
class HttpReportTransport(private val address: String) : ReportTransport {
    override suspend fun post(meta: ReportMeta, zip: ByteArray, onProgress: (Long) -> Unit): Delivery = withContext(Dispatchers.IO) {
        fun q(text: String) = urlEncode(text)
        postZip("$address?appId=${meta.appId}&app=${q(meta.appVersion)}&device=${q(meta.device)}&voter=${q(meta.voter)}${meta.answer?.let { "&answer=${q(it)}" }.orEmpty()}${if (meta.noControls) "&noControls=1" else ""}", zip, TIMEOUT_MS, onProgress)
    }

    companion object {
        const val RELAY_REPORT_URL = "https://gameport-relay.gameport.workers.dev/report"
        const val RELAY_TEST_REPORT_URL = "https://gameport-relay.gameport.workers.dev/test/report"
        private const val TIMEOUT_MS = 20_000

        fun addressFor(debuggable: Boolean) = if (debuggable) RELAY_TEST_REPORT_URL else RELAY_REPORT_URL
    }
}

/**
 * The reports that were made and not yet delivered, one file per game in a folder of GamePort's own storage. A report is made when the player
 * answers, so it holds the run that just ended, and it waits here when there is no network. At most [MAX_KEPT] are kept, none older than [MAX_AGE_MS].
 */
class ReportOutbox(private val folder: File, private val now: () -> Long = System::currentTimeMillis) {
    fun put(appId: Int, zip: ByteArray) {
        folder.mkdirs()
        val partial = File(folder, "$appId.zip.part")
        partial.writeBytes(zip)
        // Written under another name and renamed when whole, so a report cut short is never sent.
        check(partial.renameTo(File(folder, "$appId.zip"))) { "The report could not be kept." }
        tidy()
    }

    fun read(appId: Int): ByteArray? = File(folder, "$appId.zip").takeIf { it.isFile }?.readBytes()

    fun remove(appId: Int) {
        File(folder, "$appId.zip").delete()
    }

    fun madeAt(appId: Int): Long = File(folder, "$appId.zip").lastModified()

    fun waiting(): List<Int> = folder.listFiles { file -> file.isFile && file.name.endsWith(".zip") }.orEmpty().mapNotNull { it.name.removeSuffix(".zip").toIntOrNull() }

    private fun tidy() {
        val files = folder.listFiles { file -> file.isFile && file.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.lastModified() }
        files.filterIndexed { index, file -> index >= MAX_KEPT || now() - file.lastModified() > MAX_AGE_MS }.forEach { it.delete() }
    }

    companion object {
        const val MAX_KEPT = 5
        const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
    }
}

/** Sends the report kept for [appId] and forgets it when the relay has taken it or will never take it. A report that is not there is [ReportStatus.UNAVAILABLE]. */
internal suspend fun deliverReport(outbox: ReportOutbox, meta: ReportMeta, transport: ReportTransport, onProgress: (Float) -> Unit = {}): ReportStatus {
    val zip = outbox.read(meta.appId) ?: return ReportStatus.UNAVAILABLE
    return when (transport.post(meta, zip) { sent -> onProgress(sent.toFloat() / zip.size) }) {
        Delivery.SENT -> ReportStatus.SENT.also { outbox.remove(meta.appId) }
        Delivery.REFUSED -> ReportStatus.REFUSED.also { outbox.remove(meta.appId) }
        Delivery.LATER -> ReportStatus.WAITING
    }
}

/**
 * Sends the technical report of a game to the project when the player says it did not work, without asking more, and when the player asks for it by
 * hand. Sending is off with the switch of the answers (Settings > Account); the player's own request goes through anyway. A report that finds no
 * network waits on the device and goes the next time GamePort starts.
 */
@Singleton
class ReportSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reporter: ProblemReporter,
    private val verdicts: GameVerdicts,
    private val device: DeviceProfile,
    private val libraries: LibrarySender,
    private val events: GameEventLog,
) {
    private val work = ReportWork()
    private val running = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.Deferred<Result<ByteArray?>>>()

    /** What is being done for the report of each game, while something is. */
    val steps: StateFlow<Map<Int, ReportStep>> = work.steps
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val debuggable: Boolean get() = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    internal var transport: ReportTransport = HttpReportTransport(HttpReportTransport.addressFor(debuggable))
    private val outbox by lazy { ReportOutbox(File(context.filesDir, "report-outbox")) }
    private val appVersion: String by lazy { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    private fun meta(appId: Int): ReportMeta {
        val game = verdicts.book.value.games[appId]
        // A game that works but whose controls do not also sends a report: its answer is told with it, as "works, but not the controls".
        val noControls = game?.verdict == Verdict.WORKS.wire && app.gameport.core.model.Symptom.NO_CONTROLS.code in game.issues
        return ReportMeta(
            appId, appVersion, device.kind, verdicts.voterId,
            // A report goes with an answer that says something went wrong; the answer that waits for it is the one told.
            answer = game?.verdict?.takeIf { it == Verdict.FAILS.wire || it == Verdict.OFFLINE_ONLY.wire || noControls },
            noControls = noControls,
        )
    }

    /** Sends what waited for a network, when GamePort starts. */
    fun start() {
        val started = System.currentTimeMillis()
        scope.launch {
            // A report about GamePort itself is only ever kept after the player asked to send it: it goes whatever the switch says.
            for (appId in outbox.waiting().filter { verdicts.share.value || it == AppCrashLog.REPORT_APP_ID }) work.forGame(appId) {
                // One made since GamePort started belongs to an answer being given now: it goes with it.
                if (outbox.madeAt(appId) <= started) deliver(appId).also { note(appId, "a report that waited: $it") }
            }
        }
    }

    /**
     * The player said the game did not work: the report is made now, from the run that just ended, and kept on the device. It is NOT sent: it goes once, with the answer, when the
     * player is done telling what went wrong ([sendNow], or [sendByHand] with what they wrote), so the project gets one answer and one report, not one before and one after.
     */
    suspend fun prepareAfterFailure(game: Game, trigger: String? = null, retry: Boolean = false): PrepareResult = work.forGame(game.appId) {
        work.step(game.appId, ReportStep.Preparing)
        val started = System.currentTimeMillis()
        val (zip, problem) = build(game.appId, keep = true, retry = retry) { reporter.bytes(game, trigger = trigger) }
        if (zip == null) return@forGame problem ?: PrepareResult.Unavailable.also { note(game.appId, "no report to keep (the game is not installed, or the report is too large)") }
        runCatching { outbox.put(game.appId, zip) }.onFailure {
            Log.w(TAG, "${game.appId}: the report could not be kept", it)
            note(game.appId, "the report could not be kept: ${it.javaClass.simpleName}")
            return@forGame PrepareResult.Failed(it.javaClass.simpleName)
        }
        note(game.appId, "a ${zip.size}-byte report is kept after ${System.currentTimeMillis() - started} ms (file scans in ${if (NativeScan.available) "Rust" else "Kotlin"}), it goes with the answer")
        PrepareResult.Ready
    }

    /**
     * Makes a report without letting it fail silently or take forever. The making cannot be interrupted: past [PREPARE_TIMEOUT_MS] it is left to end on its own and its result
     * is dropped. Gives the report, or what went wrong (both null when there is simply none to make).
     */
    private suspend fun build(appId: Int, keep: Boolean = false, retry: Boolean = false, make: suspend () -> ByteArray?): Pair<ByteArray?, PrepareResult?> {
        // Another try after a making that took too long waits for that one, instead of starting over beside it.
        val made = running[appId]?.takeIf { retry } ?: scope.async { runCatching { make() } }
        // A new answer makes a new report: it takes the place of what was left of an earlier run.
        if (keep) running[appId] = made
        val result = withTimeoutOrNull(PREPARE_TIMEOUT_MS) { made.await() }
        if (result == null) {
            note(appId, "the report was not made after ${PREPARE_TIMEOUT_MS / 1000} s")
            return null to PrepareResult.TimedOut
        }
        running.remove(appId, made)
        val error = result.exceptionOrNull() ?: return result.getOrNull() to null
        Log.w(TAG, "$appId: the report could not be made", error)
        note(appId, "the report could not be made: ${error.javaClass.simpleName}: ${error.message.orEmpty().take(120)}")
        return null to PrepareResult.Failed(error.javaClass.simpleName)
    }

    /** Sends the kept report, saying how far it went. */
    private suspend fun deliver(appId: Int): ReportStatus {
        work.step(appId, ReportStep.Sending(0f))
        return runCatching { deliverReport(outbox, meta(appId), transport) { work.step(appId, ReportStep.Sending(it)) } }.getOrElse {
            if (it is CancellationException) throw it
            note(appId, "the report could not be sent: ${it.javaClass.simpleName}")
            ReportStatus.WAITING
        }
    }

    /** Also in the events of the game: they outlive the system's log, and go with the next report. */
    private fun note(appId: Int, message: String) {
        Log.i(TAG, "$appId: $message")
        events.note(appId, "report: $message")
    }

    /** The libraries that would go with a report of this game, for the line that tells the player what ticking the box sends. Null when the game is not installed. */
    suspend fun librariesPlan(game: Game): app.gameport.core.model.LibraryChoice.Pick? = libraries.plan(game)

    /**
     * The player asked from the game's page: the report is made now and sent, even when the automatic sending is off. With [withLibraries] the game's libraries go in the same zip (the
     * Discord name kept in the settings goes with them, the project needs it to talk about them); when they cannot go (no network, refused, too large) the plain report goes as usual.
     */
    suspend fun sendByHand(
        game: Game,
        installFailure: String? = null,
        description: String? = null,
        symptoms: Set<app.gameport.core.model.Symptom> = emptySet(),
        withLibraries: Boolean = false,
        reached: app.gameport.core.model.Reached? = null,
        onNotMade: (PrepareResult) -> Unit = {},
    ): ReportStatus = work.forGame(game.appId) {
        if (withLibraries && installFailure == null) {
            val result = work.withLibraries(game.appId) {
                work.step(game.appId, ReportStep.Preparing)
                runCatching {
                    libraries.send(game, verdicts.discordName.value, description, symptoms, reached = reached, trigger = "game-page", answer = meta(game.appId).answer) {
                        work.step(game.appId, if (it.stage == LibraryStage.SENDING) ReportStep.Sending(it.fraction) else ReportStep.Preparing)
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    Log.w(TAG, "${game.appId}: the libraries could not be sent", it)
                }.getOrNull()
            }
            note(game.appId, "the report went with the libraries: ${result ?: "failed"}")
            if (result == LibraryResult.SENT) {
                // The zip that went holds the report: the one kept for the answer must not go a second time.
                outbox.remove(game.appId)
                return@forGame ReportStatus.SENT
            }
        }
        work.step(game.appId, ReportStep.Preparing)
        val (zip, problem) = build(game.appId) { reporter.bytes(game, installFailure = installFailure, description = description, symptoms = symptoms, reached = reached, trigger = if (installFailure != null) "install-failure" else "game-page") }
        if (zip == null) {
            problem?.let(onNotMade)
            return@forGame ReportStatus.UNAVAILABLE
        }
        runCatching { outbox.put(game.appId, zip) }.onFailure {
            Log.w(TAG, "${game.appId}: the report could not be kept", it)
            return@forGame ReportStatus.UNAVAILABLE
        }
        deliver(game.appId).also { note(game.appId, "the player asked to send a ${zip.size}-byte report: $it") }
    }

    /** The player asked to send the report that was made: it goes even when the automatic sending is off. */
    suspend fun sendNow(appId: Int): ReportStatus = work.forGame(appId) { deliver(appId).also { note(appId, "the player asked to send the report: $it") } }

    /** True when a report for this game is kept on the device. */
    fun isKept(appId: Int): Boolean = appId in outbox.waiting()

    private companion object {
        const val TAG = "GPReport"
        const val PREPARE_TIMEOUT_MS = 90_000L
    }
}
