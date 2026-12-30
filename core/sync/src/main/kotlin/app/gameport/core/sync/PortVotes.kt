package app.gameport.core.sync

import android.content.Context
import android.content.pm.ApplicationInfo
import app.gameport.core.device.DeviceProfile
import app.gameport.core.model.PortReports
import app.gameport.core.model.PortVote
import app.gameport.core.model.PortVoteMessage
import app.gameport.core.settings.PortVerdicts
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The routes of the relay for the ports: the real ones for a release build, the test ones for a debug build. */
internal object PortRoutes {
    private fun base(debuggable: Boolean) = HttpSummaryTransport.RELAY + if (debuggable) "/test" else ""

    fun vote(debuggable: Boolean) = "${base(debuggable)}/port-vote"

    fun reports(debuggable: Boolean, port: String) = "${base(debuggable)}/ports/$port"
}

/** Sends the answers about the ports, keeps those that did not get through for the next time, and reads what players said of a port. */
@Singleton
class PortVotes @Inject constructor(
    @ApplicationContext private val context: Context,
    private val verdicts: PortVerdicts,
    private val device: DeviceProfile,
) {
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val debuggable: Boolean get() = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    internal var transport: VoteTransport = HttpVoteTransport(PortRoutes.vote(debuggable))
    internal var reportsTransport: (String) -> SummaryTransport = { port -> HttpSummaryTransport(PortRoutes.reports(debuggable, port)) }

    private val appVersion: String by lazy { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    /** Sends the answers when GamePort starts, and each time the player answers or changes the setting. */
    fun start() {
        scope.launch { combine(verdicts.book, verdicts.share) { book, share -> share && book.unsent().isNotEmpty() }.collect { if (it) flush() } }
    }

    /** Sends what is waiting. One run at a time, and what fails stays for the next run. */
    suspend fun flush() {
        lock.withLock {
            if (!verdicts.share.value) return
            sendPortVotes(
                verdicts.book.value.unsent(),
                { port, vote -> PortVoteMessage(port, vote.works, vote.version, appVersion, device.kind, verdicts.voterId, device.model, device.codename) },
                transport,
            ) { port, vote -> verdicts.update { it.sent(port, vote) } }
        }
    }

    /** What players said of [port]; null when the relay cannot be reached or does not answer clearly. */
    suspend fun reports(port: String): PortReports? = PortReports.parse(reportsTransport(port).get(), port)
}

/** Sends the answers one after the other. At the first one that does not get through it stops, and an answer the relay refuses is given up. */
internal suspend fun sendPortVotes(
    unsent: Map<String, PortVote>,
    message: (String, PortVote) -> PortVoteMessage,
    transport: VoteTransport,
    onSent: (String, PortVote) -> Unit,
) {
    for ((port, vote) in unsent) {
        when (transport.post(message(port, vote).toJson())) {
            Delivery.SENT, Delivery.REFUSED -> onSent(port, vote)
            Delivery.LATER -> return
        }
    }
}
