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
    private var moves = 0

    /** Runs a sign-in over [requests], opened one after the other, with [play] as the player. */
    private fun signIn(vararg requests: GuardRequest, play: suspend Player.() -> Unit): StoredCredentials = runBlocking {
        withTimeout(10_000) {
            val left = ArrayDeque(requests.toList())
            val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
            val guard = GuardSignIn({ left.removeFirstOrNull() ?: throw NoSteamAnswerException() }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, logs::add, { it.also { moves++ } }, tokenWaitMs = 1, tokenLimitMs = 200, pausesMs = listOf(1))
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
    fun `a connection lost while the code was looked for is made again, for the same request`() {
        var tries = 0
        val request = Request(onCode = { if (++tries == 1) throw NoSteamAnswerException() })
        assertEquals(tokens, signIn(request, Request(onCode = { fail("a new request") })) { asked(); guard.answer("K7XQP") })
        assertEquals(2, tries)
        assertEquals(1, moves)
    }

    @Test
    fun `a code whose answer was lost is not sent again once Steam accepted it`() {
        var sent = 0
        val request = Request(onPoll = { tokens.takeIf { sent > 0 } }, onCode = { sent++; throw NoSteamAnswerException() })
        assertEquals(tokens, signIn(request) { asked(); guard.answer("K7XQP") })
        assertEquals(1, sent)
    }

    @Test
    fun `without a network the code is asked for again, and works later on the same request`() {
        for (kind in GuardCodeKind.entries) {
            var tries = 0
            val request = Request(kind, onCode = { if (++tries <= 2) throw NoSteamAnswerException(EResult.ServiceUnavailable) })
            assertEquals(tokens, signIn(request) {
                asked()
                guard.answer("K7XQP")
                val again = asked()
                assertEquals(GuardProblem.NO_ANSWER, again.problem)
                assertEquals("ServiceUnavailable", again.steamAnswer)
                assertTrue(again.canType)
                guard.answer("K7XQP")
            })
        }
    }

    @Test
    fun `an approval in the mobile app ends the sign-in without a code`() {
        var looks = 0
        val request = Request(canApprove = true, onPoll = { tokens.takeIf { ++looks > 2 } })
        assertEquals(tokens, signIn(request) { assertTrue(asked().canApprove) })
        assertTrue(request.sent.isEmpty())
    }

    /** A request that ended at Steam while the connection was lost: the first look on the new one says so. */
    private fun endedAway(kind: GuardCodeKind? = GuardCodeKind.APP) = object : GuardRequest by Request(kind, canApprove = true, onPoll = { throw refusal(EResult.Expired) }) {
        private var asked = 0
        override val isAlive get() = ++asked > 1
    }

    @Test
    fun `a request that ended while the connection was lost is made again by itself, a few times at most`() {
        val last = Request()
        signIn(endedAway(), endedAway(), endedAway(), last) {
            val first = asked()
            repeat(2) { assertEquals(first.copy(problem = GuardProblem.NEW_APPROVAL, steamAnswer = "Expired"), asked()) }
            assertEquals(first.copy(canApprove = false, problem = GuardProblem.APPROVAL_OVER, steamAnswer = "Expired", canAskApproval = true), asked())
            guard.answer("K7XQP")
        }
        assertEquals(1, last.sent.size)
    }

    /** Refusing on the phone may be told as a request that is over: the phone must not ring again for it. */
    @Test
    fun `a request that ends with the connection open is only made again when the player asks`() {
        for (kind in listOf(GuardCodeKind.APP, null)) for (result in listOf(EResult.Expired, EResult.FileNotFound)) {
            var opened = 0
            val left = ArrayDeque(listOf(Request(kind, canApprove = true, onPoll = { throw refusal(result) }), Request(kind, canApprove = true, onPoll = { tokens })))
            val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
            val guard = GuardSignIn({ opened++; left.removeFirst() }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, pausesMs = listOf(1))
            runBlocking {
                withTimeout(10_000) {
                    val end = async { guard.run() }
                    assertFalse(asked.receive().canAskApproval)
                    val over = asked.receive()
                    assertEquals(GuardProblem.APPROVAL_OVER, over.problem)
                    assertEquals(result.name, over.steamAnswer)
                    assertTrue(over.canAskApproval)
                    kotlinx.coroutines.delay(50)
                    assertEquals(1, opened)
                    guard.askAgain()
                    guard.askAgain()
                    assertEquals(GuardProblem.NEW_APPROVAL, asked.receive().problem)
                    assertEquals(tokens, end.await())
                    assertEquals(2, opened)
                }
            }
        }
    }

    @Test
    fun `a new request without an answer is tried a few times, then Steam is said not to answer`() {
        for (kind in listOf(GuardCodeKind.APP, null)) {
            var opened = 0
            val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
            var answering = true
            val guard = GuardSignIn({
                opened++
                when {
                    opened == 1 -> endedAway(kind).also { answering = false }
                    answering -> Request(kind, canApprove = true, onPoll = { tokens })
                    else -> throw NoSteamAnswerException(EResult.Busy)
                }
            }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, pausesMs = listOf(1))
            runBlocking {
                withTimeout(10_000) {
                    val end = async { guard.run() }
                    assertNull(asked.receive().problem)
                    repeat(2) { assertEquals(GuardProblem.RECONNECTING, asked.receive().problem) }
                    // Said as it is, and again when the player's own press finds no answer either.
                    repeat(2) {
                        val silent = asked.receive()
                        assertEquals(GuardProblem.APPROVAL_NO_ANSWER, silent.problem)
                        assertEquals("Busy", silent.steamAnswer)
                        assertTrue(silent.canAskApproval)
                        answering = it == 1
                        guard.askAgain()
                    }
                    assertEquals(tokens, end.await())
                    assertEquals(6, opened)
                }
            }
        }
    }

    @Test
    fun `a code typed while a new request finds no answer is not held back`() {
        var opened = 0
        val last = Request()
        val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
        val guard = GuardSignIn({ if (++opened == 1) endedAway() else if (opened == 2) throw NoSteamAnswerException() else last }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, tokenWaitMs = 1, pausesMs = listOf(60_000))
        runBlocking {
            withTimeout(10_000) {
                val end = async { guard.run() }
                asked.receive()
                assertEquals(GuardProblem.RECONNECTING, asked.receive().problem)
                guard.answer("K7XQP")
                assertEquals(tokens, end.await())
            }
        }
        assertEquals(1, last.sent.size)
    }

    @Test
    fun `a server that says it is busy keeps its connection, one that sends elsewhere or says nothing does not`() {
        for ((result, moved) in listOf(EResult.Busy to 0, EResult.ServiceUnavailable to 0, EResult.TryAnotherCM to 1, null to 1)) {
            moves = 0
            var looks = 0
            assertEquals(tokens, signIn(Request(canApprove = true, onPoll = { if (++looks <= 2) throw NoSteamAnswerException(result) else tokens })) { asked() })
            assertEquals("$result while the approval is waited for", moved, moves)
            moves = 0
            var tries = 0
            assertEquals(tokens, signIn(Request(onCode = { if (++tries == 1) throw NoSteamAnswerException(result) })) { asked(); guard.answer("K7XQP") })
            assertEquals("$result for a code", moved, moves)
            assertEquals(2, tries)
        }
    }

    @Test
    fun `an approval works on the request made after the one that ended`() {
        assertEquals(tokens, signIn(endedAway(kind = null), Request(kind = null, canApprove = true, onPoll = { tokens })) { asked() })
    }

    @Test
    fun `an approval Steam refuses is not asked for again, and Steam's answer is said`() {
        val last = Request()
        signIn(Request(canApprove = true, onPoll = { throw refusal(EResult.AccessDenied) }), last) {
            asked()
            val over = asked()
            assertEquals(GuardProblem.APPROVAL_OVER, over.problem)
            assertEquals("AccessDenied", over.steamAnswer)
            guard.answer("K7XQP")
        }
        assertEquals(1, last.sent.size)
    }

    @Test
    fun `an e-mail request that ended while it was waited for says so, and leaves a new e-mail to ask for`() {
        val fresh = Request(GuardCodeKind.EMAIL)
        signIn(Request(GuardCodeKind.EMAIL, onPoll = { throw refusal(EResult.Expired) }), fresh) {
            asked()
            assertTrue(asked().run { canAskEmail && problem == GuardProblem.EXPIRED_CODE && steamAnswer == "Expired" })
            guard.askAgain()
            asked()
            guard.answer("NEWER")
        }
        assertEquals(1, fresh.sent.size)
    }

    @Test
    fun `an account with a code alone is no longer told of a silence once Steam has answered that the request is over`() {
        var looks = 0
        signIn(Request(onPoll = { throw if (++looks <= 3) NoSteamAnswerException() else refusal(EResult.Expired) }), Request()) {
            val first = asked()
            assertEquals(GuardProblem.RECONNECTING, asked().problem)
            assertEquals(first, asked())
            guard.answer("K7XQP")
        }
    }

    /** The device slept, or GamePort was paused, while the phone was in hand: the connection is gone, the request is not. */
    @Test
    fun `an approval given while the connection was lost is seen on the way back`() {
        var connected = true
        var looks = 0
        val request = object : GuardRequest by Request(canApprove = true, onPoll = { if (++looks == 1) null.also { connected = false } else if (connected) tokens else throw NoSteamAnswerException() }) {
            override val isAlive get() = connected
        }
        var tries = 0
        val shown = java.util.concurrent.CopyOnWriteArrayList<AuthState>()
        val result = runBlocking {
            withTimeout(10_000) {
                GuardSignIn({ request }, shown::add, reconnect = { if (++tries < 5) throw NoSteamAnswerException() else it.also { connected = true } }, pausesMs = listOf(1)).run()
            }
        }
        assertEquals(tokens, result)
        assertEquals(5, tries)
        // The trouble is said while it lasts, and taken back when it is over.
        assertEquals(listOf(null, GuardProblem.RECONNECTING, null), shown.map { (it as AuthState.AwaitingCode).problem })
        assertTrue((shown.last() as AuthState.AwaitingCode).canApprove)
    }

    @Test
    fun `the request is looked at while only a code is waited for, which keeps the connection open`() {
        for (kind in GuardCodeKind.entries) {
            val looked = CompletableDeferred<Unit>()
            var looks = 0
            val request = Request(kind, onPoll = { accepted -> if (++looks == 3) looked.complete(Unit); tokens.takeIf { accepted } })
            signIn(request) { asked(); looked.await(); guard.answer("K7XQP") }
        }
    }

    @Test
    fun `an old e-mail code leaves a new e-mail to ask for, one request a press`() {
        val fresh = Request(GuardCodeKind.EMAIL)
        // The third request must never be opened.
        signIn(Request(GuardCodeKind.EMAIL, onCode = { throw refusal(EResult.ExpiredLoginAuthCode) }), fresh, Request(GuardCodeKind.EMAIL, onCode = { fail("a request too many") })) {
            assertFalse(asked().canAskEmail)
            guard.answer("OLDER")
            assertTrue(asked().run { canAskEmail && canType })
            guard.askAgain()
            guard.askAgain()
            assertEquals(GuardProblem.NEW_REQUEST, asked().problem)
            guard.answer("NEWER")
        }
        assertEquals(listOf(GuardCodeKind.EMAIL to "NEWER"), fresh.sent)
    }

    @Test
    fun `a new e-mail asked for without a network can be asked for again`() = runBlocking {
        val fresh = Request(GuardCodeKind.EMAIL)
        val requests = ArrayDeque(listOf(Request(GuardCodeKind.EMAIL, onCode = { throw refusal(EResult.ExpiredLoginAuthCode) }), null, fresh))
        val asked = Channel<AuthState.AwaitingCode>(Channel.UNLIMITED)
        val guard = GuardSignIn({ requests.removeFirst() ?: throw NoSteamAnswerException() }, { if (it is AuthState.AwaitingCode) asked.trySend(it) }, tokenWaitMs = 1)
        withTimeout(10_000) {
            val result = async { guard.run() }
            asked.receive()
            guard.answer("OLDER")
            for (problem in listOf(GuardProblem.EXPIRED_CODE, GuardProblem.NO_ANSWER)) {
                assertTrue(asked.receive().run { this.problem == problem && canAskEmail })
                guard.askAgain()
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
        val error = runCatching { signIn(Request(kind = null, canApprove = true, onPoll = { throw refusal(EResult.AccessDenied) })) { asked() } }.exceptionOrNull() as Exception
        assertEquals(AuthState.Failed("AccessDenied"), signInFailure(error))
    }

    @Test
    fun `an accepted code is sent once, however long the token takes`() {
        var looks = 0
        val slow = Request(onPoll = { when (++looks) { in 1..8 -> null; 9 -> throw NoSteamAnswerException(); else -> tokens } })
        assertEquals(tokens, signIn(slow, Request(onCode = { fail("sent again") })) { asked(); guard.answer("K7XQP") })
        assertEquals(1, slow.sent.size)
    }

    @Test
    fun `a token that never comes ends the sign-in with the reason, without sending the code again`() {
        for ((poll, problem) in listOf<Pair<(Boolean) -> StoredCredentials?, SignInProblem>>({ _: Boolean -> null } to SignInProblem.NOT_FINISHED, { _: Boolean -> throw NoSteamAnswerException() } to SignInProblem.NO_CONNECTION)) {
            val request = Request(onPoll = poll)
            val error = runCatching { signIn(request, Request(onCode = { fail("sent again") })) { asked(); guard.answer("K7XQP") } }.exceptionOrNull() as Exception
            assertEquals(problem, signInFailure(error).problem)
            assertEquals(1, request.sent.size)
        }
    }

    @Test
    fun `the token is fetched on a new connection when the one of the code is lost`() {
        val lost = object : GuardRequest by Request(isFree = true, onPoll = { fail("looked at on a dead connection").let { null } }) {
            override val isAlive = false
        }
        val result = runBlocking { withTimeout(5_000) { GuardSignIn({ lost }, {}, reconnect = { Request(isFree = true) }).run() } }
        assertEquals(tokens, result)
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
        assertEquals(AuthState.Failed("Busy", SignInProblem.NO_CONNECTION), signInFailure(NoSteamAnswerException(EResult.Busy)))
        assertEquals(SignInProblem.AGREEMENT, signInFailure(SignInUnfinishedException(agreement = true)).problem)
        // Steam calls a token it refuses a wrong password.
        assertEquals(AuthState.Failed("InvalidPassword", SignInProblem.NOT_FINISHED), signInFailure(refusal(EResult.InvalidPassword), accepted = true))
        assertEquals(SignInProblem.REQUEST_OVER, signInFailure(refusal(EResult.Expired)).problem)
        assertEquals(AuthState.Failed("AccessDenied"), signInFailure(refusal(EResult.AccessDenied)))
        assertEquals(AuthState.Failed("broken"), signInFailure(IllegalStateException("broken")))
    }
}
