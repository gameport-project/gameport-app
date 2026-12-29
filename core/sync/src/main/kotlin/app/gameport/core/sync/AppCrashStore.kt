package app.gameport.core.sync

import java.io.File
import java.util.Properties

/** One end of a GamePort process that was not asked for, as found by any of the means there are. [text] is the whole entry, already scrubbed. */
data class AppDeath(val pid: Int, val time: Long, val kind: String, val text: String)

/**
 * GamePort's own crash log, kept in [folder]: the last [MAX_REPORTS] entries, the last actions, and what is needed to tell a crash that was not shown yet, a start that
 * never reached the home screen and a crash of the window itself. Plain files, so it works before anything else of the app does.
 */
class AppCrashStore(private val folder: File, private val now: () -> Long = System::currentTimeMillis, private val changed: () -> Unit = {}) {
    private val reports = File(folder, "reports")
    private val stateFile = File(folder, "state.properties")
    private val trailFile = File(folder, "trail.txt")
    private val state = Properties().also { loaded -> runCatching { stateFile.inputStream().use(loaded::load) } }
    private val trail = ArrayDeque<String>().also { lines -> runCatching { lines.addAll(trailFile.readLines().takeLast(MAX_TRAIL)) } }

    @Synchronized
    fun note(pid: Int, action: String) {
        trail.addLast("${now()} $pid ${action.lineSequence().first().take(MAX_ACTION)}")
        while (trail.size > MAX_TRAIL) trail.removeFirst()
        runCatching { folder.mkdirs(); trailFile.writeText(trail.joinToString("\n")) }
    }

    /** The actions of the process [pid] up to [time], oldest first, each with its distance to [time]. */
    @Synchronized
    fun actionsBefore(pid: Int, time: Long): String = trail.mapNotNull { line ->
        val parts = line.split(' ', limit = 3)
        val at = parts.getOrNull(0)?.toLongOrNull()
        if (at == null || parts.size < 3 || parts[1] != pid.toString() || at > time + CLOCK_SLACK_MS) null else "-${(time - at).coerceAtLeast(0) / 1000}s ${parts[2]}"
    }.takeLast(MAX_ACTIONS_SHOWN).joinToString("\n")

    /** The process ids of the runs before this one. */
    @get:Synchronized
    val previousPids: Set<Int> get() = numbers("pids").toSet()

    /** Whether the run before this one ended without ever reaching the home screen (as far as it said). To be asked before [startRun]. */
    @get:Synchronized
    val previousRunFellShort: Boolean get() = state.getProperty("run.pid") != null && !flag("run.home")

    /**
     * A new run of the app's process begins: what Android says of earlier ends ([deaths]) is taken in and the run before is judged. True when GamePort keeps ending
     * before its home screen, so the crash screen is to be shown instead of the app. [installedAt] tells an update apart from a failed start. [logged], when given, finds in
     * the system's log the ends of the processes it is asked about; it is called only when the run before fell short.
     */
    @Synchronized
    fun startRun(pid: Int, installedAt: Long, recorded: List<AppDeath>, logged: ((Set<Int>) -> List<AppDeath>)? = null): Boolean {
        if (state.getProperty("baseline") == null) state.setProperty("baseline", now().toString())
        val previous = state.getProperty("run.pid")?.toIntOrNull()
        if (previous != null) {
            state.setProperty("pids", (numbers("pids") + previous).takeLast(MAX_PIDS).joinToString(","))
            // The window of a crash was on the screen when that run ended: its own end is kept but not shown, or a window that crashes would come back for ever.
            if (flag("windowUp")) state.setProperty("quiet", previous.toString())
        }
        state.setProperty("windowUp", "false")
        // The run before is by now among the processes to look for.
        val deaths = recorded + if (previousRunFellShort) logged?.invoke(previousPids).orEmpty() else emptyList()
        add(deaths)
        val frozen = state.getProperty("freeze")?.toIntOrNull()
        state.remove("freeze")
        state.remove("pendingBeforeFreeze")
        var failed = number("failed")
        var errors = number("errors")
        if (previous != null) {
            val crashed = flag("run.crashed") || frozen == previous || deaths.any { it.pid == previous && it.time > number("baseline", 0L) }
            val updated = state.getProperty("run.installed") != installedAt.toString()
            if (flag("run.home") || updated) {
                failed = 0
                errors = 0
            }
            // A run that only answered a game, without any screen and without an error, says nothing either way.
            if (!flag("run.home") && (crashed || (flag("run.ui") && !updated))) {
                failed++
                if (crashed) errors++
            }
        }
        state.setProperty("failed", failed.toString())
        state.setProperty("errors", errors.toString())
        state.setProperty("run.pid", pid.toString())
        state.setProperty("run.installed", installedAt.toString())
        listOf("run.ui", "run.home", "run.crashed").forEach { state.setProperty(it, "false") }
        save()
        // Two starts in a row are enough when an error was recorded; without one, three, as a player may simply close an app twice while it opens.
        return (failed >= LOOP_WITH_ERROR && errors > 0) || failed >= LOOP_WITHOUT_ERROR
    }

    /** Ends found after the start (the system's crash log). */
    @Synchronized
    fun addDeaths(deaths: List<AppDeath>) {
        add(deaths)
        save()
    }

    private fun add(deaths: List<AppDeath>) {
        val baseline = number("baseline", 0L)
        val seen = number("seen", 0L)
        var newest = seen
        for (death in deaths.sortedBy { it.time }) {
            if (death.time <= baseline) continue
            newest = maxOf(newest, death.time)
            // The same end told twice (our handler, Android's record, the system's log) is kept once.
            if (death.pid in numbers("handled")) continue
            write(death)
            if (state.getProperty("quiet")?.toIntOrNull() != death.pid) state.setProperty("pending", "true")
        }
        state.setProperty("seen", newest.toString())
    }

    /** An uncaught exception, written while the process is still there. */
    @Synchronized
    fun crashed(death: AppDeath) {
        write(death)
        state.setProperty("run.crashed", "true")
        if (!flag("windowUp")) state.setProperty("pending", "true")
        save()
    }

    /** The main thread stopped answering. It is shown only if the run ends like this. */
    @Synchronized
    fun froze(death: AppDeath) {
        if (state.getProperty("freeze") != null) return
        write(death)
        state.setProperty("freeze", death.pid.toString())
        state.setProperty("pendingBeforeFreeze", flag("pending").toString())
        if (!flag("windowUp")) state.setProperty("pending", "true")
        save()
    }

    /** The main thread answers again: the entry stays in the log, without a window. */
    @Synchronized
    fun thawed(pid: Int) {
        if (state.getProperty("freeze") != pid.toString()) return
        state.remove("freeze")
        state.setProperty("pending", flag("pendingBeforeFreeze").toString())
        state.setProperty("handled", (numbers("handled") - pid).joinToString(","))
        reports.listFiles()?.filter { it.name.endsWith("-$pid-freeze.txt") }?.forEach { runCatching { it.appendText("\nThe app answered again after this.\n") } }
        save()
        changed()
    }

    @Synchronized
    fun screenStarted() {
        state.setProperty("run.ui", "true")
        save()
    }

    @Synchronized
    fun homeReached() {
        state.setProperty("run.home", "true")
        state.setProperty("failed", "0")
        state.setProperty("errors", "0")
        save()
    }

    /** True once for each new crash: it is marked as shown before the window is drawn, so a failure of the window never brings it back. */
    @Synchronized
    fun claimWindow(): Boolean {
        if (!flag("pending") || state.getProperty("freeze") != null) return false
        state.setProperty("pending", "false")
        state.setProperty("windowUp", "true")
        save()
        return true
    }

    @Synchronized
    fun windowClosed() {
        state.setProperty("windowUp", "false")
        save()
    }

    /** The crash screen is shown: the count starts again, so it comes back only after new failed starts. A start that failed without any error gets an entry here. */
    @Synchronized
    fun claimRecovery(withoutError: AppDeath) {
        if ((number("failed") > 0 && number("errors") == 0) || history().isEmpty()) write(withoutError)
        state.setProperty("pending", "false")
        state.setProperty("failed", "0")
        state.setProperty("errors", "0")
        save()
    }

    /** The entries, newest first. */
    @Synchronized
    fun history(): String = entries().joinToString("\n") { runCatching { it.readText() }.getOrDefault("") }

    private fun entries(): List<File> = reports.listFiles()?.filter { it.isFile }?.sortedByDescending { it.name }.orEmpty()

    private fun write(death: AppDeath) {
        runCatching {
            reports.mkdirs()
            File(reports, "%015d-%d-%s.txt".format(death.time, death.pid, death.kind)).writeText(death.text)
            entries().drop(MAX_REPORTS).forEach { it.delete() }
        }
        state.setProperty("handled", (numbers("handled") - death.pid + death.pid).takeLast(MAX_HANDLED).joinToString(","))
        changed()
    }

    private fun flag(key: String) = state.getProperty(key) == "true"

    private fun number(key: String) = state.getProperty(key)?.toIntOrNull() ?: 0

    private fun number(key: String, none: Long) = state.getProperty(key)?.toLongOrNull() ?: none

    private fun numbers(key: String): List<Int> = state.getProperty(key).orEmpty().split(',').mapNotNull { it.toIntOrNull() }

    private fun save() {
        runCatching {
            folder.mkdirs()
            val partial = File(folder, "state.part")
            partial.outputStream().use { state.store(it, null) }
            partial.renameTo(stateFile)
        }
    }

    companion object {
        const val MAX_REPORTS = 3
        private const val MAX_TRAIL = 40
        private const val MAX_ACTIONS_SHOWN = 25
        private const val MAX_ACTION = 160
        private const val MAX_PIDS = 8
        private const val MAX_HANDLED = 20
        private const val CLOCK_SLACK_MS = 2_000L
        private const val LOOP_WITH_ERROR = 2
        private const val LOOP_WITHOUT_ERROR = 3
    }
}
