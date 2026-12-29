package app.gameport.core.sync

/** Reads what Android says of the ends of GamePort's processes. */
object AppCrashReading {
    /** A crash found in the system's log: the process, when, and the lines. */
    data class Logged(val pid: Int, val time: Long, val lines: List<String>)

    /**
     * The kind of an end Android recorded, or null for an ordinary one: the player closing the app, the system taking back its memory, a force stop, an update and
     * the like are never a crash. [reason] and [status] are those of `ApplicationExitInfo`.
     */
    fun kindOf(reason: Int, status: Int): String? = when (reason) {
        4 -> "java"
        5 -> "native"
        6 -> "anr"
        7 -> "init"
        // SIGILL, SIGABRT, SIGBUS, SIGFPE, SIGSEGV: a fault. SIGKILL and the others are the system or the player.
        2 -> if (status in setOf(4, 6, 7, 8, 11)) "native" else null
        else -> null
    }

    private val line = Regex("""^\s*(\d+)\.(\d{3})\s+(\d+)\s+\d+\s+F\s+(libc|DEBUG)\s*:\s?(.*)$""")
    private val pidInMessage = Regex("""\bpid:? (\d+)""")

    /**
     * The native crashes of the processes [pids] in the lines of `logcat -v threadtime -v epoch`: the "Fatal signal" line the dying process writes itself and, when
     * the app may read them, the lines of the crash dumper about it.
     */
    fun fromLog(text: String, pids: Set<Int>): List<Logged> {
        val found = linkedMapOf<Int, Pair<Long, MutableList<String>>>()
        // The dumper writes under its own process id: its lines follow the one that names the process it dumps.
        val dumping = hashMapOf<String, Int>()
        for (raw in text.lineSequence()) {
            val (seconds, millis, writer, tag, message) = line.matchEntire(raw)?.destructured ?: continue
            val named = pidInMessage.find(message)?.groupValues?.get(1)?.toIntOrNull()
            val pid = when {
                tag == "libc" -> if (message.startsWith("Fatal signal")) named ?: writer.toIntOrNull() else null
                named != null -> named.also { dumping[writer] = it }
                else -> dumping[writer]
            }
            if (pid == null || pid !in pids) continue
            val entry = found.getOrPut(pid) { seconds.toLong() * 1000 + millis.toLong() to mutableListOf() }
            if (entry.second.size < MAX_LINES) entry.second += "$tag: $message"
        }
        return found.map { (pid, entry) -> Logged(pid, entry.first, entry.second) }
    }

    /** The main thread's part of the text trace Android keeps for a freeze, or the start of the trace when there is none. */
    fun mainThread(trace: String): String {
        val lines = trace.lines()
        val start = lines.indexOfFirst { it.startsWith("\"main\"") }
        if (start < 0) return lines.take(MAX_LINES).joinToString("\n")
        return lines.drop(start).takeWhile { it.isNotBlank() }.take(MAX_LINES).joinToString("\n")
    }

    private const val MAX_LINES = 80
}
