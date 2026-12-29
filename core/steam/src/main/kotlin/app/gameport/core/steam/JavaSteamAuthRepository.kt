package app.gameport.core.steam

import android.os.Build
import android.os.SystemClock
import app.gameport.core.model.AuthState
import app.gameport.core.model.SteamConnection
import app.gameport.core.model.SteamAccount
import app.gameport.core.steam.cache.LibraryCacheStore
import app.gameport.core.steam.session.CachedIdentity
import app.gameport.core.steam.session.SessionIdentity
import app.gameport.core.steam.session.SteamIdentityStore
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import app.gameport.core.model.SignInProblem
import app.gameport.core.model.SteamResults
import app.gameport.core.steam.session.GuardSignIn
import app.gameport.core.steam.session.NoSteamAnswerException
import app.gameport.core.steam.session.SignInUnfinishedException
import app.gameport.core.steam.session.answered
import app.gameport.core.steam.session.SteamSession
import app.gameport.core.steam.session.SteamSessionHolder
import app.gameport.core.steam.session.StoredCredentials
import app.gameport.core.steam.session.TokenStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.asStateFlow

@Singleton
class JavaSteamAuthRepository @Inject constructor(
    private val tokenStore: TokenStore,
    private val sessions: SteamSessionHolder,
    private val libraryCache: LibraryCacheStore,
    private val identities: SteamIdentityStore,
    private val achievementCache: app.gameport.core.steam.cache.AchievementCache,
    private val region: DownloadRegion,
    private val accountRegion: AccountRegion,
) : SteamAuthRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow<AuthState>(AuthState.Connecting)
    override val authState: StateFlow<AuthState> = state.asStateFlow()

    override val knownAccount: Long get() = (state.value as? AuthState.SignedIn)?.account?.steamId ?: identities.identity()?.steamId ?: 0L

    private val _offline = MutableStateFlow(false)
    override val offline: StateFlow<Boolean> = _offline.asStateFlow()

    private val _connection = MutableStateFlow(SteamConnection.ONLINE)
    override val connection: StateFlow<SteamConnection> = _connection.asStateFlow()

    private fun setConnection(value: SteamConnection) {
        if (_connection.value != value) android.util.Log.i(TAG, "connection to Steam: ${_connection.value} -> $value")
        _connection.value = value
        _offline.value = value != SteamConnection.ONLINE
    }

    private var reconnectJob: kotlinx.coroutines.Job? = null

    // When Steam last gave this account's session to another logon (0: never).
    @Volatile private var replacedAt = 0L

    private val restoreLock = Mutex()
    private var session: SteamSession? = null
    @Volatile private var signInJob: kotlinx.coroutines.Job? = null

    /** The player pressed Cancel, unlike a window that is closed: nothing of the sign-in is kept. */
    @Volatile private var cancelled = false
    @Volatile private var guardSignIn: GuardSignIn? = null

    /** The last sign-in was accepted by Steam and only the log on that follows got no answer: nothing has to be typed again. */
    @Volatile private var accepted = false

    /** Set from the start of a sign-in to its end: a second one does not start, and nothing else touches the session or the state meanwhile. */
    private val signingIn = java.util.concurrent.atomic.AtomicBoolean()
    private val deviceName = "GamePort (${Build.MODEL})"

    /** Replaced by the tests: a session of their own, without Steam. */
    internal var makeSession: () -> SteamSession = { SteamSession(region.cellId.value, accountRegion::update, identities.run { makeOwnLoginId(); ownLoginId() }) }

    /** The pauses between the tries at logging on after a sign-in. Shorter in the tests. */
    internal var logOnPausesMs = listOf(1_000L, 3_000L, 6_000L)

    override suspend fun reconnect() = withContext(Dispatchers.IO) {
        if (_offline.value) return@withContext
        session?.let { reviveOnce(it) }
        Unit
    }

    override suspend fun restoreSession() = withContext(Dispatchers.IO) {
        restoreLock.withLock { restoreOnce() }
    }

    override suspend fun resume() = withContext(Dispatchers.IO) {
        replacedAt = 0L
        restoreLock.withLock { restoreOnce() }
    }

    override val loginName: String? get() = runCatching { tokenStore.load()?.accountName }.getOrNull()

    override suspend fun sessionForGame(mayReconnect: Boolean): GameSession? = withContext(Dispatchers.IO) {
        if (identities.offlineMode.value) return@withContext null
        restoreLock.withLock {
            identities.makeOwnLoginId()
            // Before the game signs in with the usual number, GamePort leaves it.
            session?.takeIf { it.isAlive && it.ownLoginId == null }?.let { if (!mayReconnect || !reviveOnce(it)) return@withContext null }
        }
        restoreSession()
        val account = (state.value as? AuthState.SignedIn)?.account ?: return@withContext null
        val stored = tokenStore.load() ?: return@withContext null
        GameSession(account.steamId, stored.accountName, stored.refreshToken)
    }

    override suspend fun release() = withContext(Dispatchers.IO) {
        restoreLock.withLock {
            if (state.value !is AuthState.SignedIn || identities.offlineMode.value || session == null) return@withLock
            reconnectJob?.cancel()
            closeSession()
            android.util.Log.i(TAG, "nothing needs Steam now: the connection is closed until it is needed again")
        }
    }

    // Safe to call from several places (the UI, the save sync): the first one does the work.
    private suspend fun restoreOnce() {
        // A window that is made again (turned, resized) asks for the session too: a sign-in that waits for its code must not be thrown away for it.
        if (signingIn.get()) return
        val chosenOffline = identities.offlineMode.value
        val current = session
        if (state.value is AuthState.SignedIn) {
            if (chosenOffline || current?.isAlive == true) return
            // Signed in, but Steam may have dropped the connection since: every request would then fail until restart.
            // One that was taken by another GamePort or device is left to it for a while: taking it back would have it take it back again.
            if (current != null) {
                if (current.wasReplaced && recentlyReplaced(SystemClock.elapsedRealtime(), replacedAt)) return
                reviveOnce(current)
                return
            }
        }
        val stored = tokenStore.load()
        if (stored == null) {
            state.value = AuthState.SignedOut
            return
        }
        val known = identities.identity()
        if (chosenOffline && known != null) {
            goOffline(known, chosen = true)
            return
        }
        val own = newSession()
        try {
            val identity = own.logOn(stored.accountName, stored.refreshToken, deviceName)
            sessions.set(session)
            session?.let(::watch)
            identities.save(CachedIdentity(identity.steamId, identity.displayName))
            setConnection(SteamConnection.ONLINE)
            state.value = AuthState.SignedIn(identity.toAccount())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The player started a sign-in meanwhile: the session and the state are its own.
            if (signingIn.get() || session !== own) return
            closeSession()
            android.util.Log.w(TAG, "log on with the saved token failed: $e")
            // Steam refusing the token means signed out; not reaching Steam only means offline.
            if (known == null || (e is AuthenticationException && e.result?.code() !in SteamResults.TRANSIENT)) state.value = AuthState.SignedOut else goOffline(known, chosen = false)
        }
    }

    /** Keeps the account without a connection: the saved identity stands in for the session. */
    private fun goOffline(identity: CachedIdentity, chosen: Boolean) {
        closeSession()
        state.value = AuthState.SignedIn(SteamAccount(identity.steamId, identity.displayName))
        if (chosen) {
            reconnectJob?.cancel()
            setConnection(SteamConnection.OFFLINE_MODE)
        } else {
            // Steam could not be reached: keep trying in the background.
            startReconnect(null)
        }
    }

    override suspend fun setOfflineMode(enabled: Boolean) = withContext(Dispatchers.IO) {
        restoreLock.withLock {
            identities.setOfflineMode(enabled)
            if (enabled) {
                val known = identities.identity()
                    ?: (state.value as? AuthState.SignedIn)?.account?.let { CachedIdentity(it.steamId, it.displayName) }
                if (known != null) {
                    identities.save(known)
                    goOffline(known, chosen = true)
                } else {
                    identities.setOfflineMode(false)
                }
            }
        }
        if (!enabled) restoreSession()
    }

    override suspend fun beginQrSignIn() = withContext(Dispatchers.IO) {
        signIn("a QR code", byName = false) {
            newSession().authenticateWithQr(deviceName) { url ->
                state.value = AuthState.AwaitingConfirmation(url)
            }
        }
    }

    override suspend fun beginCredentialsSignIn(accountName: String, password: String) = withContext(Dispatchers.IO) {
        signIn("a name and a password", byName = true) {
            val guard = GuardSignIn(
                open = { newSession().beginWithCredentials(deviceName, accountName.trim(), password) },
                show = {
                    if ((it as? AuthState.AwaitingCode)?.problem != null) SignInLog.trouble()
                    state.value = it
                },
                log = SignInLog::note,
                reconnect = { newSession().resume(it) },
            )
            guardSignIn = guard
            try {
                guard.run()
            } finally {
                guardSignIn = null
            }
        }
    }

    override fun submitGuardCode(code: String) {
        guardSignIn?.answer(code)
    }

    override fun requestGuardAgain() {
        guardSignIn?.askAgain()
    }

    /**
     * What both sign-ins share: [authenticate] gets the credentials, which are kept for the next start, then the session logs on. More tries at that, and going on from what Steam had
     * accepted, are for a sign-in [byName] only: the one with a QR code logs on once, and its failure is told as it is.
     */
    private suspend fun signIn(way: String, byName: Boolean, authenticate: suspend () -> StoredCredentials) {
        if (!signingIn.compareAndSet(false, true)) return
        SignInLog.begin(way)
        accepted = false
        val job = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
        var saved = false
        try {
            cancelled = false
            signInJob = job
            state.value = AuthState.SigningIn
            val credentials = authenticate()
            // Approved on the phone, there is nothing left to type: the log on can last.
            if (byName) state.value = AuthState.SigningIn
            tokenStore.save(credentials)
            saved = true
            val (steam, identity) = if (byName) logOnWith(credentials) else {
                val own = session ?: throw NoSteamAnswerException()
                own to own.logOn(credentials.accountName, credentials.refreshToken, deviceName)
            }
            sessions.set(steam)
            watch(steam)
            identities.save(CachedIdentity(identity.steamId, identity.displayName))
            setConnection(SteamConnection.ONLINE)
            state.value = AuthState.SignedIn(identity.toAccount())
            SignInLog.end("signed in", success = true)
        } catch (e: Exception) {
            closeSession()
            // The player left the sign-in. Steam's library and the time limits cancel too, when nothing comes back from Steam: that has to be said.
            if (job?.isActive == false) {
                // Cancelled after Steam accepted it: the next start must not sign in by itself.
                if (cancelled && saved) tokenStore.clear()
                state.value = AuthState.SignedOut
                SignInLog.end(if (cancelled) "cancelled" else "left")
                throw e as? CancellationException ?: CancellationException("The sign-in was left")
            }
            val failure = signInFailure(e, accepted = byName && saved)
            // Steam took the sign-in and only the connection failed: the next try goes on from there. A token Steam refuses is of no use.
            accepted = byName && saved && failure.problem == SignInProblem.NO_CONNECTION
            if (byName && saved && !accepted) tokenStore.clear()
            SignInLog.trouble()
            SignInLog.end("failed${if (saved) " after Steam accepted it" else ""}: ${e.javaClass.simpleName}, ${failure.reason.takeIf { e is AuthenticationException || e is NoSteamAnswerException }}, ${failure.problem}")
            state.value = failure
        } finally {
            // The finished job would keep what it was started with, the password included.
            if (signInJob === job) signInJob = null
            signingIn.set(false)
        }
    }

    /** Logs on with the token just given. The session it came through may be lost by then, or Steam ask for another server: a new connection is tried, more than once. */
    private suspend fun logOnWith(credentials: StoredCredentials): Pair<SteamSession, SessionIdentity> {
        var tries = 0
        while (true) {
            // The present session first: a sign-in with a password may have needed more than one.
            val steam = session?.takeIf { tries == 0 && it.isAlive } ?: newSession()
            try {
                return steam to answered { steam.logOn(credentials.accountName, credentials.refreshToken, deviceName) }
            } catch (e: NoSteamAnswerException) {
                SignInLog.note("the log on got no answer: ${e.result ?: "nothing said"}")
                if (tries >= logOnPausesMs.size) throw e
                delay(logOnPausesMs[tries++])
            }
        }
    }

    override fun cancelSignIn() {
        val job = signInJob ?: return
        cancelled = true
        job.cancel()
    }

    override fun resetSignIn() {
        if (state.value !is AuthState.Failed) return
        val kept = if (accepted) tokenStore.load() else null
        accepted = false
        if (kept == null) state.value = AuthState.SignedOut else scope.launch { signIn("what Steam had accepted", byName = true) { kept } }
    }

    override suspend fun signOut() = withContext(Dispatchers.IO) {
        tokenStore.clear()
        libraryCache.clear()
        achievementCache.clear()
        identities.clear()
        reconnectJob?.cancel()
        setConnection(SteamConnection.ONLINE)
        closeSession()
        state.value = AuthState.SignedOut
    }

    /** Reconnects by itself when Steam drops the connection of [steam]. */
    private fun watch(steam: SteamSession) {
        steam.onLost = { if (session === steam) startReconnect(steam) }
    }

    /**
     * Tries to get back to Steam in the background, with growing pauses: [dead] is the session that was lost, or
     * null when GamePort never got connected. Gives up after the last pause; the next request tries again.
     */
    private fun startReconnect(dead: SteamSession?) {
        if (reconnectJob?.isActive == true) return
        val replaced = dead?.wasReplaced == true
        if (replaced) replacedAt = SystemClock.elapsedRealtime()
        android.util.Log.i(TAG, when {
            replaced -> "Steam gave the session to another logon of the account: waiting before taking it back"
            dead != null -> "the connection to Steam was lost: reconnecting"
            else -> "Steam could not be reached: trying again"
        })
        setConnection(SteamConnection.CONNECTING)
        reconnectJob = scope.launch {
            for (pause in reconnectPauses(replaced)) {
                delay(pause)
                if (identities.offlineMode.value) return@launch
                val done = restoreLock.withLock { if (dead != null) reviveOnce(dead) else retryLogOn() }
                if (done) return@launch
            }
            setConnection(SteamConnection.UNREACHABLE)
        }
    }

    /** One more try at logging on with the saved token when there is no session at all. */
    private suspend fun retryLogOn(): Boolean {
        if (session?.isAlive == true) return true
        val stored = tokenStore.load() ?: return true
        return try {
            val identity = newSession().logOn(stored.accountName, stored.refreshToken, deviceName)
            sessions.set(session)
            session?.let(::watch)
            identities.save(CachedIdentity(identity.steamId, identity.displayName))
            setConnection(SteamConnection.ONLINE)
            state.value = AuthState.SignedIn(identity.toAccount())
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            closeSession()
            false
        }
    }

    /** Logs on again with the saved token on a new connection and swaps it in. False if that did not work. */
    private suspend fun reviveOnce(dead: SteamSession): Boolean {
        if (session !== dead) return true
        val stored = tokenStore.load() ?: return false
        val fresh = makeSession()
        return try {
            val identity = fresh.logOn(stored.accountName, stored.refreshToken, deviceName)
            session = fresh
            sessions.set(fresh)
            watch(fresh)
            dead.disconnect()
            setConnection(SteamConnection.ONLINE)
            state.value = AuthState.SignedIn(identity.toAccount())
            true
        } catch (e: CancellationException) {
            fresh.disconnect()
            throw e
        } catch (e: Exception) {
            fresh.disconnect()
            false
        }
    }

    private fun newSession(): SteamSession {
        closeSession()
        return makeSession().also { session = it }
    }

    private fun closeSession() {
        sessions.set(null)
        session?.disconnect()
        session = null
    }

    private fun SessionIdentity.toAccount() = SteamAccount(steamId = steamId, displayName = displayName)
}

private const val TAG = "GPConnection"

/** What the screen is told of a sign-in that ended with [error]. [accepted]: Steam had taken the code or the approval, and it is the log on that failed. */
internal fun signInFailure(error: Exception, accepted: Boolean = false): AuthState.Failed {
    val result = (error as? AuthenticationException)?.result ?: (error as? NoSteamAnswerException)?.result
    val problem = when {
        error is SignInUnfinishedException -> if (error.agreement) SignInProblem.AGREEMENT else SignInProblem.NOT_FINISHED
        error is CancellationException || error is java.io.IOException || error is `in`.dragonbra.javasteam.steam.steamclient.AsyncJobFailedException -> SignInProblem.NO_CONNECTION
        result == null -> null
        result in TOO_MANY_RESULTS -> SignInProblem.TOO_MANY_ATTEMPTS
        result.code() in SteamResults.TRANSIENT -> SignInProblem.NO_CONNECTION
        // Steam calls a token it refuses a wrong password too: nothing is wrong with what was typed.
        accepted -> SignInProblem.NOT_FINISHED
        result in BAD_CREDENTIALS_RESULTS -> SignInProblem.BAD_CREDENTIALS
        result in REQUEST_OVER_RESULTS -> SignInProblem.REQUEST_OVER
        else -> null
    }
    return AuthState.Failed(result?.name ?: error.message.takeIf { problem == null }, problem)
}

/** Results that mean the account name or the password was wrong. */
private val BAD_CREDENTIALS_RESULTS = setOf(EResult.InvalidPassword, EResult.AccountNotFound)

/** Results that mean Steam refuses to look at this sign-in for a while, whatever was typed. */
private val TOO_MANY_RESULTS = setOf(EResult.RateLimitExceeded, EResult.AccountLoginDeniedThrottle, EResult.LimitExceeded, EResult.AccountLimitExceeded, EResult.AccountActivityLimitExceeded)

/** Results that mean the sign-in request no longer exists at Steam. */
internal val REQUEST_OVER_RESULTS = setOf(EResult.Expired, EResult.FileNotFound)
