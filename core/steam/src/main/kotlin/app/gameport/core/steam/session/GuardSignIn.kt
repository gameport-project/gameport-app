package app.gameport.core.steam.session

import app.gameport.core.model.AuthState
import app.gameport.core.model.GuardCodeKind
import app.gameport.core.model.GuardProblem
import app.gameport.core.model.SteamResults
import app.gameport.core.model.steamGuardCode
import app.gameport.core.steam.REQUEST_OVER_RESULTS
import com.google.protobuf.ByteString
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_BeginAuthSessionViaCredentials_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_PollAuthSessionStatus_Request
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.EAuthSessionGuardType
import `in`.dragonbra.javasteam.rpc.service.Authentication
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import `in`.dragonbra.javasteam.steam.authentication.CredentialsAuthSession
import `in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages
import `in`.dragonbra.javasteam.steam.steamclient.AsyncJobFailedException
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import `in`.dragonbra.javasteam.types.SteamID
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.future.await
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** Steam did not answer: the connection is lost, or the answer never came. Nothing is known about what was asked. [result] is what Steam said when it said it could not answer now. */
internal class NoSteamAnswerException(val result: EResult? = null) : IOException("Steam did not answer") {
    /** Nothing came, or Steam sends to another server. A server that says it is busy did answer: its connection is good. */
    val needsConnection: Boolean get() = result == null || result == EResult.TryAnotherCM
}

/** Steam accepted the code or the approval, and answers, but gives no session. [agreement]: it asks the account to accept an agreement first. */
internal class SignInUnfinishedException(val agreement: Boolean) : IOException("Steam gave no session")

/**
 * Runs a request to Steam and says when no answer came. Steam's library then cancels the request, which is not to be taken for the player leaving the sign-in: the page would go back
 * to its start without a word.
 */
internal suspend fun <T> answered(request: suspend () -> T): T = try {
    request()
} catch (_: CancellationException) {
    currentCoroutineContext().ensureActive()
    throw NoSteamAnswerException()
} catch (_: AsyncJobFailedException) {
    throw NoSteamAnswerException()
} catch (e: AuthenticationException) {
    throw if (e.result?.code() in SteamResults.TRANSIENT) NoSteamAnswerException(e.result) else e
}

/** A sign-in request open at Steam: the account name and the password were accepted, and Steam Guard is waited for. */
internal interface GuardRequest {
    /** Nothing is asked for: the account has no Steam Guard. */
    val isFree: Boolean

    /** The code the account can give, null for none. */
    val kind: GuardCodeKind?

    /** Where Steam says it sent the code, for an e-mail. */
    val emailHint: String?

    /** The sign-in can be approved in the Steam mobile app. */
    val canApprove: Boolean

    val pollMs: Long

    /** Steam wants an agreement to be accepted with this account before it gives a session. */
    val asksAgreement: Boolean get() = false

    /** False once the connection the request is looked at through is gone: nothing more comes from it (see [OpenRequest]). */
    val isAlive: Boolean get() = true

    /** Throws [AuthenticationException] when Steam refuses the code, and [NoSteamAnswerException] when it says nothing. */
    suspend fun sendCode(kind: GuardCodeKind, code: String)

    /** The credentials once the sign-in is accepted, null until then. */
    suspend fun poll(): StoredCredentials?
}

/**
 * The request as Steam's library has it. Its own way of waiting is not used: it asks for a code again after any error, without ever saying which one, it ends at the first look without an
 * answer, and version 1.8.0 looks every 5 milliseconds where Steam asks for 5 seconds.
 */
internal class LibraryGuardRequest(private val session: CredentialsAuthSession, private val messages: SteamUnifiedMessages, private val log: (String) -> Unit = {}, private val alive: () -> Boolean = { true }) : GuardRequest {
    override val isAlive get() = alive()
    private val types = session.allowedConfirmations.map { it.confirmationType }
    private var opened = false

    override val isFree = EAuthSessionGuardType.k_EAuthSessionGuardType_None in types
    override val kind = when {
        EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceCode in types -> GuardCodeKind.APP
        EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode in types -> GuardCodeKind.EMAIL
        else -> null
    }
    override val canApprove = EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceConfirmation in types
    override val emailHint = session.allowedConfirmations
        .firstOrNull { it.confirmationType == EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode }?.associatedMessage?.takeIf { it.isNotBlank() }
    override val pollMs = (session.pollingInterval * 1_000).toLong().coerceIn(MIN_POLL_MS, MAX_POLL_MS)
    override var asksAgreement = false
        private set

    override suspend fun sendCode(kind: GuardCodeKind, code: String) = answered {
        val type = if (kind == GuardCodeKind.APP) EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceCode else EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode
        session.sendSteamGuardCode(code, type).await()
        Unit
    }

    // Asked for here rather than through the library, which keeps two things to itself: that the request was opened on the phone, and that Steam asks for an agreement.
    override suspend fun poll(): StoredCredentials? = answered {
        val request = CAuthentication_PollAuthSessionStatus_Request.newBuilder().setClientId(session.clientID).setRequestId(ByteString.copyFrom(session.requestID)).build()
        val response = messages.createService(Authentication::class.java).pollAuthSessionStatus(request).await()
        if (response.result != EResult.OK) throw AuthenticationException("Steam ended the request", response.result)
        val body = response.body
        if (body.newClientId != 0L) session.clientID = body.newClientId
        if (body.hadRemoteInteraction && !opened) {
            opened = true
            log("the request was opened in the Steam mobile app")
        }
        if (body.agreementSessionUrl.isNotEmpty() && !asksAgreement) {
            asksAgreement = true
            log("Steam asks for an agreement to be accepted with this account")
        }
        body.takeIf { it.refreshToken.isNotEmpty() }?.let { StoredCredentials(it.accountName, it.refreshToken) }
    }

    /** The same request on the connection of [client]. */
    fun on(client: SteamClient, alive: () -> Boolean): LibraryGuardRequest {
        val moved = CredentialsAuthSession(
            client.authentication, null,
            CAuthentication_BeginAuthSessionViaCredentials_Response.newBuilder().setClientId(session.clientID).setRequestId(ByteString.copyFrom(session.requestID)).setInterval(session.pollingInterval)
                .setSteamid(accountOf(session)).addAllAllowedConfirmations(session.allowedConfirmations),
        )
        return LibraryGuardRequest(moved, client.getHandler(SteamUnifiedMessages::class.java)!!, log, alive).also {
            it.opened = opened
            it.asksAgreement = asksAgreement
        }
    }

    /** What a request is, for the log. */
    fun describe() = "$this, a look every ${session.pollingInterval} s" + if (accountOf(session) == 0L) ", without the account" else ""

    override fun toString() = types.joinToString { it.name.substringAfterLast('_') }

    companion object {
        private const val MIN_POLL_MS = 1_000L
        private const val MAX_POLL_MS = 10_000L

        /** The account a code is sent for. The library keeps it to itself, and a code sent on another connection needs it. 0 when Steam did not give it. */
        internal fun accountOf(session: CredentialsAuthSession): Long =
            (CredentialsAuthSession::class.java.getDeclaredField("steamID").apply { isAccessible = true }.get(session) as SteamID).convertToUInt64()
    }
}

/**
 * The Steam Guard part of a sign-in with an account name and a password. The code can be typed again after a refusal, with the reason, and the request is looked at meanwhile: an approval in
 * the mobile app is seen as soon as it is given, or on the way back to GamePort. A lost connection is made again for the same request with [reconnect]. A request that ended at Steam is
 * replaced by a new one ([open]) at the next code, so nothing else has to be typed again, or when the player asks for a new approval. Each new request rings on the phone, and Steam may tell a
 * refusal there as a request that is over: one is only made by itself, a few times at most, when the request ended while the connection was lost.
 *
 * [log] is given facts only: never the account, the code or what Steam sent.
 */
internal class GuardSignIn(
    private val open: suspend () -> GuardRequest,
    private val show: (AuthState) -> Unit,
    private val log: (String) -> Unit = {},
    private val reconnect: suspend (GuardRequest) -> GuardRequest = { it },
    private val tokenWaitMs: Long = 1_000L,
    private val tokenLimitMs: Long = 60_000L,
    private val pausesMs: List<Long> = RETRY_PAUSES_MS,
) {
    @Volatile private var pending: CompletableDeferred<Step>? = null
    private lateinit var current: OpenRequest
    private val request: GuardRequest get() = current.present

    /** The present request has ended at Steam. */
    private var over = false
    private var attempt = 0
    private var renewals = 0

    /** Found while a code was sent again: the first time had worked. */
    private var ready: StoredCredentials? = null

    @Volatile private var askedAt = 0L

    /** The code the player typed. */
    fun answer(typed: String) {
        val waiting = pending ?: return
        val code = steamGuardCode(typed)
        // How long it is and how long it took tell a doubled letter or a code that is too old, without telling the code.
        log("a code was given: ${typed.length} characters typed, ${code.length} sent, ${(System.nanoTime() - askedAt) / 1_000_000_000} s after it was asked for")
        if (code.isNotEmpty() && request.kind != null) waiting.complete(Step.Typed(code))
    }

    /** The player asks for a new e-mail, or a new approval. A second press finds nothing waiting, so one press makes one request. */
    fun askAgain() {
        val waiting = pending ?: return
        if (request.kind == GuardCodeKind.EMAIL || (over && request.canApprove)) waiting.complete(Step.Again)
    }

    suspend fun run(): StoredCredentials {
        renew()
        var problem: GuardProblem? = null
        var steamAnswer: String? = null
        while (true) {
            if (request.isFree) return credentials()
            val step = waitForPlayer(problem, steamAnswer)
            if (step is Step.Approved) return step.credentials.also { log("Steam accepted the sign-in") }
            attempt++
            show(AuthState.SigningIn)
            steamAnswer = null
            problem = try {
                val accepted = when (step) {
                    is Step.Typed -> check(request.kind!!, step.code)
                    else -> false.also { renew() }
                }
                when {
                    accepted -> null
                    step is Step.Again && request.kind != GuardCodeKind.EMAIL -> GuardProblem.NEW_APPROVAL
                    else -> GuardProblem.NEW_REQUEST
                }
            } catch (e: NoSteamAnswerException) {
                log("no answer from Steam for the ${if (step is Step.Typed) "code" else "new request"}: ${e.result ?: "nothing said"}")
                steamAnswer = e.result?.name
                if (step is Step.Again && request.kind != GuardCodeKind.EMAIL) GuardProblem.APPROVAL_NO_ANSWER else GuardProblem.NO_ANSWER
            } catch (e: AuthenticationException) {
                log("Steam refused the code: ${e.result}")
                steamAnswer = e.result?.name
                when (e.result) {
                    EResult.InvalidLoginAuthCode, EResult.TwoFactorCodeMismatch -> GuardProblem.WRONG_CODE
                    EResult.ExpiredLoginAuthCode -> GuardProblem.EXPIRED_CODE
                    else -> throw e
                }
            }
            // Outside of the above: a code that was accepted is used up, and is not sent again whatever comes next.
            if (problem == null) return credentials()
        }
    }

    private suspend fun renew() {
        current = OpenRequest(open(), reconnect, log, pausesMs)
        over = false
        log("Steam asks for: ${(request as? LibraryGuardRequest)?.describe() ?: request}")
    }

    /** Sends [code], on a new request when the present one has ended. True once Steam accepts it, false when that new request needs another code: Steam sent a new e-mail for it. */
    private suspend fun check(kind: GuardCodeKind, code: String): Boolean {
        var renewed = false
        var again = false
        var move = false
        while (true) {
            if (over) {
                renew()
                renewed = true
                if (request.isFree) return true
                // The code of the mobile app belongs to the account; the one of an e-mail, to the request it was sent for.
                if (kind != GuardCodeKind.APP || request.kind != GuardCodeKind.APP) return false
            }
            try {
                if (again || !request.isAlive) {
                    again = true
                    if (move || !request.isAlive) current.move()
                    // The code may have arrived and only its answer been lost: Steam would refuse it the second time.
                    ready = request.poll()
                    if (ready != null) return true
                }
                request.sendCode(kind, code)
                log("Steam accepted the code")
                return true
            } catch (e: NoSteamAnswerException) {
                if (again) throw e
                again = true
                move = e.needsConnection
                delay(pausesMs.first())
            } catch (e: AuthenticationException) {
                if (renewed || e.result !in REQUEST_OVER_RESULTS) throw e
                log("the request has ended (${e.result}): a new one is made")
                over = true
                again = false
                move = false
            }
        }
    }

    /** What Steam gives once the sign-in is accepted: at once, or a moment later, until [tokenLimitMs]. */
    private suspend fun credentials(): StoredCredentials = ready ?: withTimeoutOrNull(tokenLimitMs) { current.follow(tokenWaitMs) } ?: run {
        log("the sign-in was accepted, but Steam gave no token")
        throw if (current.heard) SignInUnfinishedException(request.asksAgreement) else NoSteamAnswerException()
    }

    /** Waits for a code or for Steam to accept the request (the approval in the mobile app), whichever comes first. */
    private suspend fun waitForPlayer(problem: GuardProblem?, steamAnswer: String?): Step = coroutineScope {
        val given = CompletableDeferred<Step>()
        fun asked(problem: GuardProblem?, steamAnswer: String?) = AuthState.AwaitingCode(request.kind, request.emailHint, request.canApprove && !over, problem, steamAnswer, attempt, canAskApproval = request.canApprove && over && request.kind != GuardCodeKind.EMAIL).also {
            if (it.kind == null && !request.canApprove) throw AuthenticationException("Steam asks for a confirmation GamePort does not know: $request")
        }
        var shown = asked(problem, steamAnswer)
        askedAt = System.nanoTime()
        pending = given
        show(shown)
        try {
            while (!over) {
                val looking = async {
                    try {
                        Step.Approved(current.follow(request.pollMs) { lasting, answer -> show(if (lasting) shown.copy(problem = GuardProblem.RECONNECTING, steamAnswer = answer) else shown) })
                    } catch (e: AuthenticationException) {
                        Step.Ended(e)
                    }
                }
                val step = select {
                    // First, so that it wins when both are there: what Steam gave must not be thrown away for a code.
                    looking.onAwait { it }
                    given.onAwait { it }
                }
                looking.cancelAndJoin()
                if (step !is Step.Ended) return@coroutineScope step
                over = true
                log("the request ended while it was waited for: ${step.reason.result}")
                val ended = step.reason.result
                val approvable = shown.canApprove && shown.kind != GuardCodeKind.EMAIL
                if (approvable && ended in REQUEST_OVER_RESULTS && current.unseen && renewals < MAX_RENEWALS) {
                    renewals++
                    val renewing = async { approvalAgain { answer -> show(shown.copy(problem = GuardProblem.RECONNECTING, steamAnswer = answer)) } }
                    // A code typed meanwhile makes its own request.
                    val typed = select<Step?> {
                        renewing.onAwait { null }
                        given.onAwait { it }
                    }
                    if (typed != null) {
                        renewing.cancelAndJoin()
                        return@coroutineScope typed
                    }
                    val failure = renewing.await()
                    if (failure == null) {
                        if (request.isFree) return@coroutineScope Step.Approved(credentials())
                        shown = asked(GuardProblem.NEW_APPROVAL, ended?.name)
                        show(shown)
                        continue
                    }
                    if (failure is NoSteamAnswerException) {
                        show(asked(GuardProblem.APPROVAL_NO_ANSWER, failure.result?.name))
                        continue
                    }
                    if (shown.kind == null) throw failure
                    show(asked(GuardProblem.APPROVAL_OVER, (failure as? AuthenticationException)?.result?.name))
                    continue
                }
                when {
                    shown.kind == GuardCodeKind.EMAIL -> show(asked(GuardProblem.EXPIRED_CODE, ended?.name))
                    // Nothing else can be done with this account: the sign-in ends with what Steam said.
                    shown.kind == null && ended !in REQUEST_OVER_RESULTS -> throw step.reason
                    approvable -> show(asked(GuardProblem.APPROVAL_OVER, ended?.name))
                    // The code of the mobile app is as good for the new request made when it is given.
                    else -> show(shown)
                }
            }
            given.await()
        } finally {
            pending = null
        }
    }

    /** Makes a new request in place of the one that ended, so that it can be approved, with a few tries when Steam does not answer ([onSilence]). Null once it is there, else why there is none. */
    private suspend fun approvalAgain(onSilence: (steamAnswer: String?) -> Unit): Exception? {
        var tries = 0
        while (true) {
            try {
                renew()
                return null
            } catch (e: NoSteamAnswerException) {
                log("no answer from Steam for a new request: ${e.result ?: "nothing said"}")
                if (++tries >= RENEWAL_TRIES) return e
                onSilence(e.result?.name)
                delay(pausesMs[tries.coerceAtMost(pausesMs.lastIndex)])
            } catch (e: AuthenticationException) {
                log("Steam refused a new request: ${e.result}")
                return e
            }
        }
    }

    private sealed interface Step {
        class Typed(val code: String) : Step
        data object Again : Step
        class Approved(val credentials: StoredCredentials) : Step
        class Ended(val reason: AuthenticationException) : Step
    }

    private companion object {
        /** Each new request rings on the phone, and Steam counts them. */
        const val MAX_RENEWALS = 2
        const val RENEWAL_TRIES = 3
    }
}
