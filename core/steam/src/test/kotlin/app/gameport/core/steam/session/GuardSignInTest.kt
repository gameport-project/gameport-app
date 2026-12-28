package app.gameport.core.steam.session

import app.gameport.core.model.AuthState
import app.gameport.core.model.GuardCodeKind
import app.gameport.core.model.GuardProblem
import app.gameport.core.model.SignInProblem
import app.gameport.core.steam.signInFailure
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GuardSignInTest {
    private val tokens = StoredCredentials("account", "token")

    /** A request at a make-believe Steam: [onCode] answers each code (nothing thrown: accepted), [onPoll] each look at the request. */
    private inner class Request(
        override val kind: GuardCodeKind? = GuardCodeKind.APP,
        override val canApprove: Boolean = false,
        override val isFree: Boolean = false,
        private val onPoll: (accepted: Boolean) -> StoredCredentials? = { accepted -> tokens.takeIf { accepted } },
        private val onCode: (String) -> Unit = {},
    ) : GuardRequest {
        val sent = mutableListOf<Pair<GuardCodeKind, String>>()
        private var accepted = isFree
        override val emailHint = "mail.example".takeIf { kind == GuardCodeKind.EMAIL }
        override val pollMs = 5L
        override suspend fun sendCode(kind: GuardCodeKind, code: String) {
            sent += kind to code
            onCode(code)
            accepted = true
        }

        override suspend fun poll() = onPoll(accepted)
    }

    private fun refusal(result: EResult) = AuthenticationException("refused", result)

    private class Player(val guard: GuardSignIn, val asked: Channel<AuthState.AwaitingCode>) {
        suspend fun asked() = asked.receive()
    }

    private val logs = mutableListOf<String>()

    /** Runs a sign-in over [requests], opened one after the other, with [play] as the player. */
    private fun signIn(vararg requests: Request, play: suspend Player.() -> Unit): StoredCredentials = runBlocking {
        withTimeout(10_000) {
            val left = ArrayDeque(requests.toList())
            val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
            val guard = GuardSignIn({ left.removeFirstOrNull() ?: throw NoSteamAnswerException() }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, logs::add, tokenWaitMs = 1, tokenLimitMs = 200)
            val result = async { runCatching { guard.run() } }
            Player(guard, asked).play()
            result.await().getOrThrow()
        }
    }

    @Test
    fun `the code goes to Steam as the kind the account uses`() {
        for (kind in GuardCodeKind.entries) {
            val request = Request(kind)
            assertEquals(tokens, signIn(request) { assertEquals(kind, asked().kind); guard.answer(" k7x qp") })
            assertEquals(listOf(kind to "K7XQP"), request.sent)
        }
    }

    @Test
    fun `an account without Steam Guard is asked for nothing`() {
        assertEquals(tokens, signIn(Request(kind = null, isFree = true)) {})
    }

    @Test
    fun `a wrong code is said each time, and the next one works on the same request`() {
        val request = Request(onCode = { if (it != "RIGHT") throw refusal(EResult.TwoFactorCodeMismatch) })
        signIn(request) {
            assertNull(asked().problem)
            guard.answer("WRONG")
            val second = asked()
            assertEquals(GuardProblem.WRONG_CODE, second.problem)
            assertEquals("TwoFactorCodeMismatch", second.steamAnswer)
            guard.answer("WRONG")
            // Two refusals in a row are two states: the screen shows the second one too.
            val third = asked()
            assertEquals(GuardProblem.WRONG_CODE, third.problem)
            assertFalse(second == third)
            guard.answer("RIGHT")
        }
        assertEquals(3, request.sent.size)
    }

    @Test
    fun `an old code is said to be old`() {
        val request = Request(GuardCodeKind.EMAIL, onCode = { if (it != "RIGHT") throw refusal(EResult.ExpiredLoginAuthCode) })
        signIn(request) {
            asked()
            guard.answer("OLDER")
            assertEquals(GuardProblem.EXPIRED_CODE, asked().problem)
            guard.answer("RIGHT")
        }
    }

    @Test
    fun `too many attempts end the sign-in with that reason, not as a wrong code`() {
        for (result in listOf(EResult.RateLimitExceeded, EResult.AccountLoginDeniedThrottle)) {
            val error = runCatching {
                signIn(Request(onCode = { throw refusal(result) })) { asked(); guard.answer("K7XQP") }
            }.exceptionOrNull() as AuthenticationException
            assertEquals(AuthState.Failed(result.name, SignInProblem.TOO_MANY_ATTEMPTS), signInFailure(error))
        }
    }

    @Test
    fun `a request that ended is made again and gets the same code of the mobile app`() {
        for (gone in listOf(EResult.Expired, EResult.FileNotFound)) {
            val fresh = Request()
            assertEquals(tokens, signIn(Request(onCode = { throw refusal(gone) }), fresh) { asked(); guard.answer("K7XQP") })
            assertEquals(listOf(GuardCodeKind.APP to "K7XQP"), fresh.sent)
        }
    }

    @Test
    fun `a request that ended needs the code of the new e-mail`() {
        val fresh = Request(GuardCodeKind.EMAIL)
        signIn(Request(GuardCodeKind.EMAIL, onCode = { throw refusal(EResult.Expired) }), fresh) {
            asked()
            guard.answer("OLDER")
            assertEquals(GuardProblem.NEW_REQUEST, asked().problem)
            assertTrue(fresh.sent.isEmpty())
            guard.answer("NEWER")
        }
        assertEquals(listOf(GuardCodeKind.EMAIL to "NEWER"), fresh.sent)
    }

    @Test
    fun `a connection lost while the code was looked for is made again by itself`() {
        val fresh = Request()
        assertEquals(tokens, signIn(Request(onCode = { throw NoSteamAnswerException() }), fresh) { asked(); guard.answer("K7XQP") })
        assertEquals(1, fresh.sent.size)
    }

    @Test
    fun `without a network the code is asked for again, and the sign-in is not lost`() = runBlocking {
        val requests = ArrayDeque(listOf(Request(onCode = { throw NoSteamAnswerException() }), null, Request()))
        val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
        val guard = GuardSignIn({ requests.removeFirst() ?: throw NoSteamAnswerException() }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, tokenWaitMs = 1)
        withTimeout(10_000) {
            val result = async { guard.run() }
            asked.receive()
            guard.answer("K7XQP")
            assertEquals(GuardProblem.NO_ANSWER, asked.receive().problem)
            guard.answer("K7XQP")
            assertEquals(tokens, result.await())
        }
    }

    @Test
    fun `an approval in the mobile app ends the sign-in without a code`() {
        var looks = 0
        val request = Request(canApprove = true, onPoll = { tokens.takeIf { ++looks > 2 } })
        assertEquals(tokens, signIn(request) { assertTrue(asked().canApprove) })
        assertTrue(request.sent.isEmpty())
    }

    @Test
    fun `an approval that can no longer come leaves the code, without counting as a try`() {
        val fresh = Request()
        signIn(Request(canApprove = true, onPoll = { throw refusal(EResult.Expired) }), fresh) {
            val first = asked()
            val second = asked()
            assertEquals(GuardProblem.APPROVAL_OVER, second.problem)
            assertFalse(second.canApprove)
            assertEquals(first.attempt, second.attempt)
            guard.answer("K7XQP")
        }
        assertEquals(1, fresh.sent.size)
    }

    @Test
    fun `an old e-mail code leaves a new e-mail to ask for, one request a press`() {
        val fresh = Request(GuardCodeKind.EMAIL)
        // The third request must never be opened.
        signIn(Request(GuardCodeKind.EMAIL, onCode = { throw refusal(EResult.ExpiredLoginAuthCode) }), fresh, Request(GuardCodeKind.EMAIL, onCode = { fail("a request too many") })) {
            assertFalse(asked().canAskEmail)
            guard.answer("OLDER")
            assertTrue(asked().run { canAskEmail && canType })
            guard.askEmail()
            guard.askEmail()
            assertEquals(GuardProblem.NEW_REQUEST, asked().problem)
            guard.answer("NEWER")
        }
        assertEquals(listOf(GuardCodeKind.EMAIL to "NEWER"), fresh.sent)
    }

    @Test
    fun `an e-mail request lost with the network only leaves a new e-mail to ask for`() = runBlocking {
        val fresh = Request(GuardCodeKind.EMAIL)
        val requests = ArrayDeque(listOf(Request(GuardCodeKind.EMAIL, onCode = { throw NoSteamAnswerException() }), null, null, fresh))
        val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
        val guard = GuardSignIn({ requests.removeFirst() ?: throw NoSteamAnswerException() }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, tokenWaitMs = 1)
        withTimeout(10_000) {
            val result = async { guard.run() }
            asked.receive()
            guard.answer("OLDER")
            // Once for the code, once for a press without a network.
            repeat(2) {
                assertTrue(asked.receive().run { problem == GuardProblem.NO_ANSWER && canAskEmail && !canType })
                guard.askEmail()
            }
            assertEquals(GuardProblem.NEW_REQUEST, asked.receive().problem)
            guard.answer("NEWER")
            assertEquals(tokens, result.await())
        }
    }

    @Test
    fun `a code typed while the approval is awaited is the one that counts`() {
        val request = Request(canApprove = true)
        assertEquals(tokens, signIn(request) { assertTrue(asked().canApprove); guard.answer("K7XQP") })
        assertEquals(listOf(GuardCodeKind.APP to "K7XQP"), request.sent)
    }

    @Test
    fun `a few looks without an answer do not end the approval`() {
        var looks = 0
        assertEquals(tokens, signIn(Request(canApprove = true, onPoll = { when (++looks) { 1, 2, 4, 5 -> throw NoSteamAnswerException(); 6 -> tokens; else -> null } })) { asked() })
        assertEquals(6, looks)
    }

    @Test
    fun `an account with the approval alone is told why it ended`() {
        fun endOf(error: Exception) = signInFailure(runCatching { signIn(Request(kind = null, canApprove = true, onPoll = { throw error })) { asked() } }.exceptionOrNull() as Exception)
        assertEquals(AuthState.Failed(null, SignInProblem.NO_CONNECTION), endOf(NoSteamAnswerException()))
        assertEquals(AuthState.Failed("Expired", SignInProblem.REQUEST_OVER), endOf(refusal(EResult.Expired)))
    }

    @Test
    fun `an accepted code is sent once, however long the token takes`() {
        var looks = 0
        val slow = Request(onPoll = { when (++looks) { in 1..8 -> null; 9 -> throw NoSteamAnswerException(); else -> tokens } })
        assertEquals(tokens, signIn(slow, Request(onCode = { fail("sent again") })) { asked(); guard.answer("K7XQP") })
        assertEquals(1, slow.sent.size)
    }

    @Test
    fun `a token that never comes ends the sign-in as no answer, without sending the code again`() {
        for (poll in listOf<(Boolean) -> StoredCredentials?>({ null }, { throw NoSteamAnswerException() })) {
            val request = Request(onPoll = poll)
            val error = runCatching { signIn(request, Request(onCode = { fail("sent again") })) { asked(); guard.answer("K7XQP") } }.exceptionOrNull() as Exception
            assertEquals(SignInProblem.NO_CONNECTION, signInFailure(error).problem)
            assertEquals(1, request.sent.size)
        }
    }

    @Test
    fun `the token is not waited for on a dead connection`() = runBlocking {
        var looks = 0
        val dead = object : GuardRequest by Request(isFree = true, onPoll = { looks++; throw NoSteamAnswerException() }) {
            override val isAlive = false
        }
        val error = withTimeout(5_000) { runCatching { GuardSignIn({ dead }, {}, tokenLimitMs = 60_000).run() }.exceptionOrNull() }
        assertTrue(error is NoSteamAnswerException)
        assertEquals(1, looks)
    }

    @Test
    fun `a request the library cancels is no answer, while leaving the sign-in stays leaving`() = runBlocking {
        try {
            answered { CompletableFuture<Unit>().also { it.cancel(true) }.await() }
            fail("an answer was made up")
        } catch (_: NoSteamAnswerException) {
        }
        val seen = CompletableDeferred<Throwable>()
        val job = launch { try { answered { CompletableFuture<Unit>().await() } } catch (e: Throwable) { seen.complete(e); throw e } }
        kotlinx.coroutines.yield()
        job.cancelAndJoin()
        assertTrue(seen.await() is CancellationException)
    }

    @Test
    fun `nothing logged tells the code or the account`() {
        signIn(Request(GuardCodeKind.EMAIL, onCode = { if (it != "RIGHT") throw refusal(EResult.InvalidLoginAuthCode) })) {
            asked(); guard.answer("WRONG"); asked(); guard.answer("RIGHT")
        }
        assertTrue(logs.isNotEmpty())
        for (secret in listOf("WRONG", "RIGHT", "account", "token")) assertTrue(logs.none { secret in it })
    }

    @Test
    fun `the reasons of a failure`() {
        assertEquals(SignInProblem.BAD_CREDENTIALS, signInFailure(refusal(EResult.InvalidPassword)).problem)
        assertEquals(SignInProblem.NO_CONNECTION, signInFailure(NoSteamAnswerException()).problem)
        assertEquals(SignInProblem.NO_CONNECTION, signInFailure(refusal(EResult.TryAnotherCM)).problem)
        assertEquals(SignInProblem.REQUEST_OVER, signInFailure(refusal(EResult.Expired)).problem)
        assertEquals(AuthState.Failed("AccessDenied"), signInFailure(refusal(EResult.AccessDenied)))
        assertEquals(AuthState.Failed("broken"), signInFailure(IllegalStateException("broken")))
    }
}
