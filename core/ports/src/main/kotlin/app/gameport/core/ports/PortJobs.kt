package app.gameport.core.ports

import app.gameport.core.install.ForegroundWork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The work on the ports, one at a time for each. Whatever a piece of work throws ends in [onFailed] and nowhere else: a port that cannot be installed never closes
 * GamePort, nor stops what goes on for the games.
 */
class PortJobs(
    private val scope: CoroutineScope,
    private val foreground: ForegroundWork,
    private val onFailed: (id: String, error: Throwable) -> Unit,
    /** The work was stopped, even before it began. Not called when another piece of work for the port has taken its place. */
    private val onStopped: (id: String) -> Unit,
) {
    private val jobs = HashMap<String, Job>()

    fun isActive(id: String): Boolean = synchronized(this) { jobs[id]?.isActive == true }

    /** Starts [work] for the port, or returns false when some is going on. [then] is called when it ended without being stopped. */
    fun start(id: String, then: () -> Unit = {}, work: suspend () -> Unit): Boolean = synchronized(this) {
        val before = jobs[id]
        if (before?.isActive == true) return false
        foreground.begin()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            // One that was stopped may still be putting its things away.
            before?.join()
            try {
                work()
            } catch (e: CancellationException) {
                // Something inside gave up by itself while nobody stopped the work: a failure like another.
                if (!isActive) throw e
                onFailed(id, e)
            } catch (e: Throwable) {
                onFailed(id, e)
            }
        }
        jobs[id] = job
        job.invokeOnCompletion { cause ->
            foreground.end()
            val mine = synchronized(this) { (jobs[id] === job).also { if (it) jobs.remove(id) } }
            if (cause != null) { if (mine) onStopped(id) } else then()
        }
        job.start()
        true
    }

    fun stop(id: String) = synchronized(this) { jobs[id] }?.cancel() ?: Unit

    fun stopAll() = synchronized(this) { jobs.values.toList() }.forEach { it.cancel() }
}
