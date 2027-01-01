package app.gameport.core.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import app.gameport.core.model.PortReports
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What players said of the ports whose card was highlighted, kept while GamePort runs: each port is asked for once. */
@Singleton
class PortReportsCache @Inject constructor(private val votes: PortVotes) {
    private val kept = MutableStateFlow<Map<String, PortReports>>(emptyMap())
    private val asking = ConcurrentHashMap.newKeySet<String>()

    val known: StateFlow<Map<String, PortReports>> = kept.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** [load], for who does not wait for the answer. */
    fun ask(port: String) {
        scope.launch { runCatching { load(port) } }
    }

    /** Reads the answers about [port] unless they were read already. A read that got no answer is tried again the next time. */
    suspend fun load(port: String) {
        if (port in kept.value || !asking.add(port)) return
        try {
            votes.reports(port)?.let { answer -> kept.update { it + (port to answer) } }
        } finally {
            asking.remove(port)
        }
    }
}
