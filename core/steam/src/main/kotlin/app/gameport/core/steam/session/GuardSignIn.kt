package app.gameport.core.steam.session

import app.gameport.core.model.AuthState
import app.gameport.core.model.GuardCodeKind
import app.gameport.core.model.GuardProblem
import app.gameport.core.model.SteamResults
import app.gameport.core.model.steamGuardCode
import app.gameport.core.steam.REQUEST_OVER_RESULTS
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.EAuthSessionGuardType
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import `in`.dragonbra.javasteam.steam.authentication.CredentialsAuthSession
import `in`.dragonbra.javasteam.steam.steamclient.AsyncJobFailedException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.future.await
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** Steam did not answer: the connection is lost, or the answer never came. Nothing is known about what was asked. */
internal class NoSteamAnswerException : IOException("Steam did not answer")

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
    throw if (e.result?.code() in SteamResults.TRANSIENT) NoSteamAnswerException() else e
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

    /** False once the connection the request was made on is gone: nothing more comes from it. */
    val isAlive: Boolean get() = true

    /** Throws [AuthenticationException] when Steam refuses the code, and [NoSteamAnswerException] when it says nothing. */
    suspend fun sendCode(kind: GuardCodeKind, code: String)

    /** The credentials once the sign-in is accepted, null until then. */
    suspend fun poll(): StoredCredentials?
}

/** The request as Steam's library has it. Its own way of waiting is not used: it asks for a code again after any error, without ever saying which one. */
internal class LibraryGuardRequest(private val session: CredentialsAuthSession, private val alive: () -> Boolean = { true }) : GuardRequest {
    override val isAlive get() = alive()
    private val types = session.allowedConfirmations.map { it.confirmationType }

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

    override suspend fun sendCode(kind: GuardCodeKind, code: String) = answered {
        val type = if (kind == GuardCodeKind.APP) EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceCode else EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode
        session.sendSteamGuardCode(code, type).await()
        Unit
    }

    override suspend fun poll(): StoredCredentials? = answered {
        session.pollAuthSessionStatus().await()?.takeIf { it.refreshToken.isNotEmpty() }?.let { StoredCredentials(it.accountName, it.refreshToken) }
    }

    override fun toString() = types.joinToString { it.name.substringAfterLast('_') }

    private companion object {
        const val MIN_POLL_MS = 1_000L
        const val MAX_POLL_MS = 10_000L
    }
}

/**
 * The Steam Guard part of a sign-in with an account name and a password. The code can be typed again after a refusal, with the reason, and an approval in the mobile app is waited for at
 * the same time when Steam allows it. A request that ended at Steam, or a lost connection, is put right with a new request ([open]) at the next code, so nothing else has to be typed again.
 *
 * [log] is given facts only: never the account, the code or what Steam sent.
 */
internal class GuardSignIn(
    private val open: suspend () -> GuardRequest,
    private val show: (AuthState) -> Unit,
    private val log: (String) -> Unit = {},
    private val tokenWaitMs: Long = 1_000L,
    private val tokenLimitMs: Long = 30_000L,
) {
    @Volatile private var pending: CompletableDeferred<Step>? = null
    private lateinit var request: GuardRequest

    /** The present request cannot be used any more. */
    private var over = false
    private var attempt = 0

    @Volatile private var askedAt = 0L

    /** The code the player typed. */
    fun answer(typed: String) {
        val waiting = pending ?: return
        val code = steamGuardCode(typed)
        // How long it is and how long it took tell a doubled letter or a code that is too old, without telling the code.
        log("a code was given: ${typed.length} characters typed, ${code.length} sent, ${(System.nanoTime() - askedAt) / 1_000_000_000} s after it was asked for")
        if (code.isNotEmpty()) waiting.complete(Step.Typed(code))
    }

    /** The player asks for a new e-mail. A second press finds nothing waiting, so one press makes one request. */
    fun askEmail() {
        val waiting = pending ?: return
        if (request.kind == GuardCodeKind.EMAIL) waiting.complete(Step.NewEmail)
    }

    suspend fun run(): StoredCredentials {
        renew()
        var problem: GuardProblem? = null
        var steamAnswer: String? = null
        while (true) {
            if (request.isFree) return credentials()
            val step = waitForPlayer(problem, steamAnswer)
            if (step is Step.Approved) return step.credentials
            attempt++
            show(AuthState.SigningIn)
            steamAnswer = null
            problem = try {
                val accepted = when (step) {
                    is Step.Typed -> check(request.kind!!, step.code)
                    else -> false.also { renew() }
                }
                if (accepted) null else GuardProblem.NEW_REQUEST
            } catch (_: NoSteamAnswerException) {
                over = true
                log("no answer from Steam for the code")
                GuardProblem.NO_ANSWER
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
        request = open()
        over = false
        log("Steam asks for: $request")
    }

    /** Sends [code], on a new request when the present one has ended. True once Steam accepts it, false when that new request needs another code: Steam sent a new e-mail for it. */
    private suspend fun check(kind: GuardCodeKind, code: String): Boolean {
        var renewed = false
        while (true) {
            if (over) {
                renew()
                renewed = true
                if (request.isFree) return true
                // The code of the mobile app belongs to the account; the one of an e-mail, to the request it was sent for.
                if (kind != GuardCodeKind.APP || request.kind != GuardCodeKind.APP) return false
            }
            try {
                request.sendCode(kind, code)
                return true
            } catch (e: NoSteamAnswerException) {
                if (renewed) throw e
            } catch (e: AuthenticationException) {
                if (renewed || e.result !in REQUEST_OVER_RESULTS) throw e
            }
            log("the request has ended or Steam does not answer: a new one is made")
            over = true
        }
    }

    /** What Steam gives once the sign-in is accepted: at once, or a moment later. A look without an answer is made again, until [tokenLimitMs] or the end of the connection. */
    private suspend fun credentials(): StoredCredentials = withTimeoutOrNull(tokenLimitMs) {
        var found: StoredCredentials? = null
        while (found == null) {
            found = try {
                request.poll()
            } catch (_: NoSteamAnswerException) {
                null
            }
            if (found == null && !request.isAlive) return@withTimeoutOrNull null
            if (found == null) delay(tokenWaitMs)
        }
        found
    } ?: run {
        log("the sign-in was accepted, but Steam gave no token")
        throw NoSteamAnswerException()
    }

    /** Waits for a code or for the approval in the mobile app, whichever comes first. */
    private suspend fun waitForPlayer(problem: GuardProblem?, steamAnswer: String?): Step = coroutineScope {
        val given = CompletableDeferred<Step>()
        val shown = AuthState.AwaitingCode(request.kind, request.emailHint, request.canApprove && !over, problem, steamAnswer, attempt)
        if (shown.kind == null && !shown.canApprove) throw AuthenticationException("Steam asks for a confirmation GamePort does not know: $request")
        askedAt = System.nanoTime()
        if (shown.kind != null) pending = given
        show(shown)
        try {
            if (shown.canApprove) {
                val approval = async { waitForApproval() }
                val step = select {
                    given.onAwait { it }
                    approval.onAwait { it }
                }
                approval.cancel()
                if (step !is Step.ApprovalOver) return@coroutineScope step
                over = true
                // Nothing else can be done with this account: the sign-in ends with the reason, a lost connection or what Steam said.
                if (shown.kind == null) throw step.reason
                show(shown.copy(canApprove = false, problem = GuardProblem.APPROVAL_OVER, steamAnswer = null))
            }
            given.await()
        } finally {
            pending = null
        }
    }

    private suspend fun waitForApproval(): Step {
        var silent = 0
        while (true) {
            delay(request.pollMs)
            try {
                request.poll()?.let { return Step.Approved(it) }
                silent = 0
            } catch (e: NoSteamAnswerException) {
                if (++silent >= SILENT_POLLS) return Step.ApprovalOver(e).also { log("no answer from Steam while the approval was waited for") }
            } catch (e: AuthenticationException) {
                return Step.ApprovalOver(e).also { log("the approval is over: ${e.result}") }
            }
        }
    }

    private sealed interface Step {
        class Typed(val code: String) : Step
        data object NewEmail : Step
        class Approved(val credentials: StoredCredentials) : Step
        class ApprovalOver(val reason: Exception) : Step
    }

    private companion object {
        const val SILENT_POLLS = 3
    }
}
