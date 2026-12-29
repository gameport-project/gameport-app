package app.gameport.core.sync

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.DeadSystemException
import android.os.Debug
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import app.gameport.core.device.DeviceProfile
import app.gameport.core.model.AppTrail
import app.gameport.core.settings.GameVerdicts
import app.gameport.core.steam.session.SteamIdentityStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The crash log of the GamePort app itself, apart from the games. Set up from `attachBaseContext`, the first moment of the process, and built on the framework and
 * plain files only: no database, account, network or injected object, so it works when the rest of the app does not. Nothing here may throw.
 */
object AppCrashLog {
    /** The relay keeps reports by game: the reports about GamePort itself go under this number, the largest it takes, which is no Steam app. */
    const val REPORT_APP_ID = 2_000_000_000

    /** The readable copy, in the app's folder of the shared storage (`Android/data/<package>/files`), which a computer can read without any permission. */
    const val READABLE_COPY = "gameport-crash.txt"

    private const val FREEZE_SECONDS = 10
    private const val IDLE_WATCH_MS = 5_000L
    private const val STARTUP_WATCH_MS = 60_000L
    private const val HOME_SETTLE_MS = 3_000L

    private lateinit var context: Context
    private var store: AppCrashStore? = null

    /**
     * The account's display name, to take it out of every entry. A plain value, read at the very start from what was kept of the last sign-in: the crash handler and the
     * freeze watch must not build anything of the app to know it.
     */
    @Volatile
    private var accountName: String? = null

    /** GamePort keeps ending before its home screen: the crash screen is shown instead of the app, until the player opens it anyway. */
    @Volatile
    var recovery = false

    private val _revision = MutableStateFlow(0)

    /** Changes when an entry is added after the start, so a screen already open can look again. */
    val revision: StateFlow<Int> = _revision

    @Volatile private var activities = 0
    @Volatile private var atHome = false
    private var attachedAt = 0L
    private val pid get() = Process.myPid()

    fun attach(base: Context) {
        runCatching {
            context = base
            attachedAt = SystemClock.uptimeMillis()
            accountName = runCatching { SteamIdentityStore.displayNameOf(base) }.getOrNull()
            installHandler()
            val made = AppCrashStore(File(base.filesDir, "app-crash"), changed = ::publish)
            store = made
            AppTrail.sink = { made.note(pid, scrub(it)) }
            // Only the app's own process keeps track of its runs; an uncaught exception is written from any of them.
            if (Application.getProcessName() != base.packageName) return
            // Before Android 11 the system's crash log is the only trace of a native crash: a start-up after one that fell short needs it at once, to judge it.
            val needsLog = Build.VERSION.SDK_INT < Build.VERSION_CODES.R
            val readAtOnce = needsLog && made.previousRunFellShort
            recovery = made.startRun(pid, installedAt(), exitDeaths(made), if (needsLog) ({ pids -> loggedDeaths(made, pids) }) else null)
            AppTrail.note("process started")
            watchMainThread()
            // Otherwise the system's crash log is read away from the start-up.
            if (!readAtOnce) Thread({ runCatching { made.addDeaths(loggedDeaths(made, made.previousPids)); publish(); _revision.value++ } }, "gp-crash-scan").start()
            publish()
        }
    }

    /** Follows the screens of the app, for the last actions and for the freeze watch. */
    fun watch(application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                activities++
                AppTrail.note("${activity.javaClass.simpleName} on screen")
            }

            override fun onActivityStopped(activity: Activity) {
                activities--
                AppTrail.note("${activity.javaClass.simpleName} off screen")
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** The account signed in, when it is known or changes: the readable copy is written again without its name. */
    fun accountKnown(name: String) {
        if (name.isBlank() || name == accountName) return
        accountName = name
        Thread({ publish() }, "gp-crash-copy").start()
    }

    /** The app's own screen is being created: from here a run that does not reach the home screen counts as a failed start. */
    fun screenStarting() {
        runCatching { store?.screenStarted() }
    }

    /** A page of the app is shown. When it is still there a moment later, with the main thread answering, the start succeeded. */
    fun pageShown(page: String) {
        AppTrail.note("page $page")
        if (atHome) return
        Handler(Looper.getMainLooper()).postDelayed({
            atHome = true
            runCatching { store?.homeReached() }
        }, HOME_SETTLE_MS)
    }

    fun claimWindow(): Boolean = runCatching { store?.claimWindow() == true }.getOrDefault(false)

    fun windowClosed() {
        runCatching { store?.windowClosed() }
    }

    fun claimRecovery() {
        runCatching { store?.claimRecovery(entry("startup", "main", "GamePort ended several times in a row before its home screen, and no error was recorded.", System.currentTimeMillis(), pid)) }
    }

    /** The entries, newest first; empty when nothing ever went wrong. */
    fun history(): String = runCatching { store?.history().orEmpty() }.getOrDefault("")

    /** The report about GamePort itself, as the relay takes a report. */
    fun zip(): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes, Charsets.UTF_8).use { zip ->
            zip.textEntry("README.txt", "GamePort app report: an unexpected end of GamePort itself, not of a game. gameport-crash.txt holds the last entries, newest first, with the last actions before each.\n")
            zip.textEntry("report.json", ReportRedactor.clean(facts(), names()))
            zip.textEntry("gameport-crash.txt", ReportRedactor.clean(history(), names()))
        }
        return bytes.toByteArray()
    }

    /** Sends the report, on the player's request: the same outbox and relay as a game's report, so it waits there when there is no connection. */
    suspend fun send(): ReportStatus = runCatching {
        val outbox = ReportOutbox(File(context.filesDir, "report-outbox"))
        outbox.put(REPORT_APP_ID, zip())
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val meta = ReportMeta(REPORT_APP_ID, versionName(), DeviceProfile(context).kind, GameVerdicts.voterIdOf(context))
        deliverReport(outbox, meta, HttpReportTransport(HttpReportTransport.addressFor(debuggable)))
    }.getOrDefault(ReportStatus.UNAVAILABLE)

    /** Saves the log in Downloads and returns the file's name, or null when it could not be written. No permission is needed for a file of one's own. */
    fun saveToDownloads(): String? = runCatching {
        val name = "gameport-crash-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { it.write(ReportRedactor.clean(history(), names()).toByteArray()) } ?: return null
        name
    }.getOrNull()

    private fun publish() {
        runCatching {
            // Cleaned again here: an entry may have been written before a name to hide was known.
            val text = ReportRedactor.clean(history(), names())
            val folder = context.getExternalFilesDir(null) ?: return
            if (text.isNotEmpty()) File(folder, READABLE_COPY).writeText(text)
        }
    }

    private fun installHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                // The system itself going down takes every app with it: not GamePort's crash.
                if (generateSequence(error) { it.cause }.take(8).none { it is DeadSystemException }) {
                    store?.crashed(entry("java", thread.name, error.stackTraceToString().take(MAX_BODY), System.currentTimeMillis(), pid))
                }
            } catch (ignored: Throwable) {
                // Writing the log must never replace the crash it was writing about.
            } finally {
                previous?.uncaughtException(thread, error)
            }
        }
    }

    private fun exitDeaths(store: AppCrashStore): List<AppDeath> = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        manager.getHistoricalProcessExitReasons(context.packageName, 0, 16).mapNotNull { info ->
            val kind = AppCrashReading.kindOf(info.reason, info.status) ?: return@mapNotNull null
            val body = "Android recorded: ${ExitReasons.name(info.reason)} status=${info.status} importance=${info.importance} description=${info.description}\n" + traceOf(info)
            entry(kind, "(not told)", body, info.timestamp, info.pid, store)
        }
    }.getOrDefault(emptyList())

    private fun traceOf(info: ApplicationExitInfo): String = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
        val bytes = info.traceInputStream?.use { stream -> stream.readNBytesCompat(MAX_TRACE) } ?: return ""
        when (info.reason) {
            // From Android 12 the trace of a native crash is a tombstone; only its words are kept, never the copy of the memory.
            ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashSummary.of(bytes).orEmpty()
            ApplicationExitInfo.REASON_ANR -> AppCrashReading.mainThread(bytes.toString(Charsets.UTF_8))
            else -> ""
        }
    }.getOrDefault("")

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun loggedDeaths(store: AppCrashStore, pids: Set<Int>): List<AppDeath> = runCatching {
        if (pids.isEmpty()) return emptyList()
        val process = ProcessBuilder("logcat", "-d", "-b", "crash", "-b", "main", "-v", "threadtime", "-v", "epoch", "libc:F", "DEBUG:F", "*:S").redirectErrorStream(true).start()
        var text = ""
        val reader = Thread { runCatching { text = process.inputStream.bufferedReader().readText() } }.apply { start() }
        reader.join(TimeUnit.SECONDS.toMillis(3))
        process.destroy()
        AppCrashReading.fromLog(text, pids).map { entry("native", "(see below)", it.lines.joinToString("\n"), it.time, it.pid, store) }
    }.getOrDefault(emptyList())

    private fun entry(kind: String, thread: String, body: String, time: Long, of: Int, from: AppCrashStore? = store): AppDeath {
        val header = """
            === GamePort unexpected end ===
            kind: $kind
            time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(time))}
            gameport: ${versionName()}
            device: ${Build.MANUFACTURER} ${Build.MODEL}
            android: ${Build.VERSION.RELEASE} (sdk ${Build.VERSION.SDK_INT}) ${Build.DISPLAY}
            process: ${Application.getProcessName()} (pid $of)
            thread: $thread
        """.trimIndent()
        val actions = from?.actionsBefore(of, time).orEmpty().ifEmpty { "(none recorded)" }
        // The header is GamePort's own and holds version numbers that look like addresses; the rest can hold anything.
        return AppDeath(of, time, kind, ReportRedactor.clean(header, names()) + "\n\n" + scrub(body) + "\n\nlast actions:\n" + actions + "\n")
    }

    private fun scrub(text: String) = ReportRedactor.clean(text, names(), strict = true)

    private fun names(): List<String> = listOfNotNull(
        accountName,
        runCatching { GameVerdicts.discordNameOf(context) }.getOrNull(),
        runCatching { ReportRedactor.deviceName(Settings.Global.getString(context.contentResolver, "device_name"), Build.MODEL) }.getOrNull(),
        runCatching { ReportRedactor.deviceName(Settings.Secure.getString(context.contentResolver, "bluetooth_name"), Build.MODEL) }.getOrNull(),
    )

    private fun facts(): String {
        fun q(value: Any) = "\"" + value.toString().replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""
        return linkedMapOf<String, Any>(
            "created" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date()),
            "gameport" to versionName(),
            "game.name" to "GamePort (the app itself)",
            "game.steamAppId" to REPORT_APP_ID,
            "report.trigger" to "app-crash",
            "device.manufacturer" to Build.MANUFACTURER,
            "device.model" to Build.MODEL,
            "device.android" to Build.VERSION.SDK_INT,
        ).entries.joinToString(",\n", "{\n", "\n}\n") { (key, value) -> "  ${q(key)}: ${q(value)}" }
    }

    private fun versionName(): String = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "unknown"

    private fun installedAt(): Long = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)

    /** A window of the app is on screen, or the app is still starting: the only times a main thread that does not answer is a freeze. */
    private fun watched() = activities > 0 || (!atHome && SystemClock.uptimeMillis() - attachedAt < STARTUP_WATCH_MS)

    /**
     * Records a main thread that stops answering for [FREEZE_SECONDS] seconds while the app is on screen or starting. The seconds are counted by turns of this
     * thread, not by the clock, so a device asleep or a process put on hold is not a freeze. With nothing to watch, the main thread is left alone and this one looks less often.
     */
    private fun watchMainThread() {
        val main = Handler(Looper.getMainLooper())
        Thread({
            var waiting = 0
            var recorded = false
            val answered = java.util.concurrent.atomic.AtomicBoolean(true)
            while (true) {
                try {
                    Thread.sleep(if (watched()) 1_000 else IDLE_WATCH_MS)
                    if (answered.get()) {
                        if (recorded) store?.thawed(pid)
                        recorded = false
                        waiting = 0
                        if (watched()) {
                            answered.set(false)
                            main.post { answered.set(true) }
                        }
                        continue
                    }
                    if (!watched() || Debug.isDebuggerConnected()) {
                        waiting = 0
                        continue
                    }
                    if (++waiting == FREEZE_SECONDS) {
                        val stack = Looper.getMainLooper().thread.stackTrace.joinToString("\n") { "    at $it" }
                        store?.froze(entry("freeze", "main", "The main thread did not answer for $FREEZE_SECONDS seconds.\n$stack", System.currentTimeMillis(), pid))
                        recorded = true
                    }
                } catch (e: InterruptedException) {
                    return@Thread
                } catch (ignored: Throwable) {
                }
            }
        }, "gp-freeze-watch").apply { isDaemon = true }.start()
    }

    private const val MAX_BODY = 30_000
    private const val MAX_TRACE = 1_000_000
}
