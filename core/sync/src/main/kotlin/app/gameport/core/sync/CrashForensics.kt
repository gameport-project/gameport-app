package app.gameport.core.sync

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * What a developer needs to find where a game died, in one file (crash-forensics.txt): for each of the last three runs how Android says it ended (reason, status, importance,
 * and the system's trace when it gave one), how long before the end the game was last heard of, and, for a native crash printed in the log, the signal, the address that faulted,
 * and each frame of the call stack as a module with its module-relative address and the build id of the library, which is what a symbol file resolves.
 *
 * Everything here is plain text work, so it can be tested on a computer.
 */
object CrashForensics {
    /** One step of a call stack as the system's crash dumper prints it in the log. */
    data class Frame(val index: Int, val pc: String, val module: String, val symbol: String?, val buildId: String?) {
        fun describe(): String = "#${index.toString().padStart(2, '0')} pc 0x$pc $module" + (symbol?.let { "  $it" }.orEmpty()) + (buildId?.let { "  BuildId: $it" }.orEmpty())
    }

    /** The line that says which signal killed the process. */
    data class Fault(val signal: Int, val name: String, val code: String?, val address: String, val thread: String?)

    /** A call stack with the fault that came before it and the abort message, when there was one. */
    data class Block(val fault: Fault?, val abort: String?, val frames: List<Frame>)

    private val FATAL = Regex("""Fatal signal (\d+) \((\w+)\)(?:, code (-?\d+) \(([^)]*)\))?[^\n]*?fault addr (\S+) in tid \d+ \(([^)]*)\)""")
    private val FRAME = Regex("""#(\d+)\s+pc\s+([0-9a-fA-F]+)\s+(\S+)(.*)$""")
    private val BUILD_ID = Regex("""\(BuildId:\s*([0-9a-fA-F]+)\)""")
    private val ABORT = Regex("""Abort message: '?(.*?)'?\s*$""")
    private const val MAX_FRAMES = 30
    private const val MAX_BLOCKS = 2

    /** The call stacks printed in [log], in order, with the fault that came before each; the last [MAX_BLOCKS] only. */
    fun blocks(log: String): List<Block> {
        val blocks = mutableListOf<Block>()
        var fault: Fault? = null
        var abort: String? = null
        var frames = mutableListOf<Frame>()
        fun close() {
            if (frames.isNotEmpty()) blocks += Block(fault, abort, frames.take(MAX_FRAMES))
            frames = mutableListOf()
        }
        for (line in log.lineSequence()) {
            FATAL.find(line)?.let { m ->
                close()
                fault = Fault(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3].ifEmpty { null }?.let { code -> m.groupValues[4].ifEmpty { null }?.let { "$code ($it)" } ?: code }, m.groupValues[5], m.groupValues[6].ifEmpty { null })
                abort = null
            }
            ABORT.find(line)?.let { abort = it.groupValues[1].take(300) }
            val frame = FRAME.find(line) ?: continue
            val index = frame.groupValues[1].toIntOrNull() ?: continue
            if (index == 0) close()
            val rest = frame.groupValues[4]
            val buildId = BUILD_ID.find(rest)?.groupValues?.get(1)
            val symbol = rest.replace(BUILD_ID, "").trim().let { if (it.startsWith("(") && it.endsWith(")")) it.substring(1, it.length - 1) else it }.ifEmpty { null }
            frames += Frame(index, frame.groupValues[2].trimStart('0').ifEmpty { "0" }, frame.groupValues[3].substringAfterLast('/'), symbol, buildId)
        }
        close()
        return blocks.takeLast(MAX_BLOCKS)
    }

    /** One end of a process as Android recorded it. */
    data class Exit(val time: Long, val pid: Int?, val reason: String, val status: String, val importance: String, val description: String)

    fun exits(previousExit: String): List<Exit> = previousExit.lineSequence().filter { it.startsWith("time=") }.mapNotNull { line ->
        fun field(key: String) = Regex("(?:^| )$key=(\\S*)").find(line)?.groupValues?.get(1).orEmpty()
        val time = field("time").toLongOrNull() ?: return@mapNotNull null
        Exit(time, field("pid").toIntOrNull(), field("reason"), field("status"), field("importance"), line.substringAfter("description=", "").trim())
    }.toList()

    private val CALL_LINE = Regex("""^(\d\d):(\d\d):(\d\d) \+([\d.]+)s pid=(\d+) """)
    private val LOG_LINE = Regex("""^(\d\d-\d\d) (\d\d:\d\d:\d\d)\.\d+\s+(\d+)\s+\d+ [A-Z] """)

    /**
     * The seconds between the last sign the game gave before [exit] (a call of its hook to GamePort, or a line of its log, whichever is later) and the end of the process, or null when
     * neither says anything of that process. [calls] is hook-calls.txt (a clock time without a date), [logs] are texts in the system log's own form.
     */
    fun silenceSeconds(exit: Exit, calls: String, logs: List<String>, zone: TimeZone = TimeZone.getDefault()): Long? {
        val pid = exit.pid ?: return null
        val end = Calendar.getInstance(zone).apply { timeInMillis = exit.time }
        val endOfDay = end.get(Calendar.HOUR_OF_DAY) * 3600L + end.get(Calendar.MINUTE) * 60L + end.get(Calendar.SECOND)
        var best: Long? = null
        // Calls: only the clock is known, the day is taken to be the day of the end (or the one before).
        var lastRelative = -1.0
        var lastClock = -1L
        // Most lines are of other processes: the number is looked for before the line is taken apart.
        val number = pid.toString()
        for (line in calls.lineSequence()) {
            if (number !in line) continue
            val m = CALL_LINE.find(line) ?: continue
            if (m.groupValues[5].toIntOrNull() != pid) continue
            val relative = m.groupValues[4].toDoubleOrNull() ?: continue
            if (relative >= lastRelative) {
                lastRelative = relative
                lastClock = m.groupValues[1].toLong() * 3600 + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()
            }
        }
        if (lastClock >= 0) {
            val gap = Math.floorMod(endOfDay - lastClock, 86_400L)
            if (gap < 6 * 3600) best = gap
        }
        val format = SimpleDateFormat("yyyy MM-dd HH:mm:ss", Locale.ROOT).apply { timeZone = zone }
        val year = end.get(Calendar.YEAR)
        var latestLog: Long? = null
        for (log in logs) for (line in log.lineSequence()) {
            if (number !in line) continue
            val m = LOG_LINE.find(line) ?: continue
            if (m.groupValues[3].toIntOrNull() != pid) continue
            // The log gives no year: it is the year of the end, or the one before when that would put the line after the end (an end on the first days of January, a line of December).
            val sameYear = runCatching { format.parse("$year ${m.groupValues[1]} ${m.groupValues[2]}")?.time }.getOrNull() ?: continue
            val at = if (sameYear > exit.time + 86_400_000L) runCatching { format.parse("${year - 1} ${m.groupValues[1]} ${m.groupValues[2]}")?.time }.getOrNull() ?: continue else sameYear
            if (latestLog == null || at > latestLog) latestLog = at
        }
        latestLog?.let { at ->
            val gap = (exit.time - at) / 1000
            if (gap in 0 until 6 * 3600) best = if (best == null) gap else minOf(best, gap)
        }
        return best
    }

    /**
     * The file, or null when there is nothing to put in it. [previousExit] is the list of ends (previous-exit.txt), [exitTraces] what the hook kept of the system's traces,
     * [summary] the readable form of the system's binary tombstone, [logs] the game's log files by name (the call stacks are looked for in all of them).
     */
    fun of(previousExit: String, exitTraces: String, summary: String?, logs: Map<String, String>, calls: String, zone: TimeZone = TimeZone.getDefault()): String? {
        val ends = exits(previousExit).take(3)
        val stacks = logs.entries.flatMap { (name, text) -> blocks(text).map { name to it } }.distinctBy { (_, block) -> block.frames.map { "${it.module}${it.pc}" } }.takeLast(MAX_BLOCKS)
        if (ends.isEmpty() && stacks.isEmpty() && exitTraces.isBlank() && summary == null) return null
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).apply { timeZone = zone }
        return buildString {
            appendLine("How the last runs ended, with what a developer needs to find where. Times are of the device.")
            if (ends.isEmpty()) {
                appendLine("No end recorded by Android: the system tells a game how its last run ended only when the game runs again (and only from Android 11), so a report made right after a crash holds none.")
            }
            ends.forEachIndexed { index, end ->
                appendLine()
                appendLine("run ${index + 1} (newest first): ended ${stamp.format(java.util.Date(end.time))}, pid ${end.pid ?: "?"}, reason ${end.reason}, status ${end.status}, importance ${end.importance}")
                if (end.description.isNotEmpty()) appendLine("  description: ${end.description.take(300)}")
                val silence = silenceSeconds(end, calls, logs.values.toList(), zone)
                appendLine("  last sign of the game before the end: " + (silence?.let { "$it s before" } ?: "unknown (nothing in the calls or the log carries this process)"))
            }
            if (exitTraces.isNotBlank()) {
                appendLine()
                appendLine("traces the system kept for these ends (first lines of each):")
                appendLine(exitTraces.trimEnd())
            }
            if (summary != null) {
                appendLine()
                appendLine("newest binary trace the system kept, read:")
                appendLine(summary)
            }
            if (stacks.isEmpty()) {
                appendLine()
                appendLine("call stack in the game's log: none printed")
            }
            stacks.forEach { (name, block) ->
                appendLine()
                val fault = block.fault
                appendLine("call stack printed in $name" + (fault?.let { ": signal ${it.signal} (${it.name})${it.code?.let { code -> ", code $code" }.orEmpty()}, fault address ${it.address}${it.thread?.let { thread -> ", thread $thread" }.orEmpty()}" } ?: ""))
                block.abort?.takeIf { it.isNotBlank() }?.let { appendLine("  abort message: $it") }
                block.frames.forEach { appendLine("  ${it.describe()}") }
            }
        }.trimEnd()
    }
}
