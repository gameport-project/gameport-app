package app.gameport.core.sync

import android.content.Context
import android.content.pm.ApplicationInfo
import app.gameport.core.device.DeviceProfile
import app.gameport.core.model.OfficialClientEvent
import app.gameport.core.model.OfficialClientMessage
import app.gameport.core.settings.GameVerdicts
import app.gameport.core.settings.OfficialClientStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tells the relay that Valve's own Steam client did not connect for a game, as the answers of the player are sent: only when they share, and what does not get through is kept for the next
 * time, for a day. Nothing about the account or the player goes (see [OfficialClientMessage]).
 */
@Singleton
class OfficialClientSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: OfficialClientStore,
    private val verdicts: GameVerdicts,
    private val device: DeviceProfile,
) {
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val debuggable: Boolean get() = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    internal var transport: VoteTransport = HttpVoteTransport(addressFor(debuggable))
    private val appVersion: String by lazy { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    /** Sends what waits when GamePort starts, and each time a run fails. What does not get through is tried again at the next of those. */
    fun start() {
        scope.launch { combine(store.book, verdicts.share) { book, share -> share && book.unsent.isNotEmpty() }.collect { if (it) runCatching { flush() } } }
    }

    suspend fun flush() {
        lock.withLock {
            store.update { it.withoutOld(System.currentTimeMillis()) }
            if (!verdicts.share.value) return
            val day = LocalDate.now(ZoneOffset.UTC).toString()
            sendOfficialClientEvents(
                store.book.value.unsent,
                { event -> OfficialClientMessage(event, appVersion, device.kind, device.model, device.codename, onceFor(verdicts.voterId, event.build, day)) },
                transport,
            ) { event -> store.update { it.sent(event) } }
        }
    }

    internal companion object {
        private const val RELAY = "https://gameport-relay.gameport.workers.dev"

        /** The real route for a release build, the test route (its own table in the relay) for a debug build. */
        fun addressFor(debuggable: Boolean) = if (debuggable) "$RELAY/test/official-client" else "$RELAY/official-client"

        /** A number for this device, this build of the client and this day: the random number of the votes cannot be found from it, nor the number of another day. */
        fun onceFor(voter: String, build: String, day: String): String =
            MessageDigest.getInstance("SHA-256").digest("official-client|$voter|$build|$day".toByteArray()).take(16).joinToString("") { "%02x".format(it) }
    }
}

/** Sends the events one after the other. It stops at the first that does not get through; one the relay refuses is given up, so it cannot block the others. */
internal suspend fun sendOfficialClientEvents(unsent: List<OfficialClientEvent>, message: (OfficialClientEvent) -> OfficialClientMessage, transport: VoteTransport, onSent: (OfficialClientEvent) -> Unit) {
    for (event in unsent) {
        when (transport.post(message(event).toJson())) {
            Delivery.SENT, Delivery.REFUSED -> onSent(event)
            Delivery.LATER -> return
        }
    }
}
