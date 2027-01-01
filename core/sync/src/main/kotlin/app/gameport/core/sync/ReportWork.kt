package app.gameport.core.sync

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What is being done for the report of a game, for the windows that wait on it. */
sealed interface ReportStep {
    /** Another report with libraries is going: these are large and go one at a time. */
    data object Waiting : ReportStep

    data object Preparing : ReportStep

    /** [fraction] of the file that went, from 0 to 1. */
    data class Sending(val fraction: Float) : ReportStep
}

/**
 * Orders the work on the reports and tells where it stands. One game is worked on at a time for that game only: a report being sent for a game never holds back the report of
 * another one.
 */
class ReportWork {
    private val games = ConcurrentHashMap<Int, Mutex>()
    private val libraries = Mutex()
    private val _steps = MutableStateFlow<Map<Int, ReportStep>>(emptyMap())
    val steps: StateFlow<Map<Int, ReportStep>> = _steps.asStateFlow()

    fun step(appId: Int, step: ReportStep) = _steps.update { it + (appId to step) }

    suspend fun <T> forGame(appId: Int, work: suspend () -> T): T = games.getOrPut(appId) { Mutex() }.withLock {
        try {
            work()
        } finally {
            _steps.update { it - appId }
        }
    }

    /** For a sending with libraries, which holds a large file in memory: one at a time, and the wait is said. */
    suspend fun <T> withLibraries(appId: Int, waitMs: Long = LIBRARY_WAIT_MS, work: suspend () -> T): T? {
        if (libraries.isLocked) step(appId, ReportStep.Waiting)
        // Null when the wait is too long: the report then goes without the libraries.
        var locked = false
        withTimeoutOrNull(waitMs) {
            libraries.lock()
            locked = true
        }
        if (!locked) return null
        return try {
            work()
        } finally {
            libraries.unlock()
        }
    }

    private companion object {
        const val LIBRARY_WAIT_MS = 120_000L
    }
}

/** Calls [onStall] once when [moved] is not called for [timeoutMs]: a connection that stops taking an upload would otherwise keep it waiting with no end. */
internal class StallGuard(private val timeoutMs: Long, private val onStall: () -> Unit) : AutoCloseable {
    private val last = AtomicLong(System.nanoTime())
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "report-stall").apply { isDaemon = true } }

    init {
        val every = (timeoutMs / 4).coerceAtLeast(1)
        timer.scheduleWithFixedDelay({
            if (System.nanoTime() - last.get() > TimeUnit.MILLISECONDS.toNanos(timeoutMs)) {
                timer.shutdown()
                runCatching(onStall)
            }
        }, every, every, TimeUnit.MILLISECONDS)
    }

    fun moved() = last.set(System.nanoTime())

    override fun close() {
        timer.shutdownNow()
    }
}
