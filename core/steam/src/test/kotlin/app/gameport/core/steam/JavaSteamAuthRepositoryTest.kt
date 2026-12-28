package app.gameport.core.steam

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.gameport.core.model.AuthState
import app.gameport.core.model.GuardCodeKind
import app.gameport.core.model.SignInProblem
import app.gameport.core.steam.cache.AchievementCache
import app.gameport.core.steam.cache.CachedLibrary
import app.gameport.core.steam.cache.LibraryCacheStore
import app.gameport.core.steam.session.GuardRequest
import app.gameport.core.steam.session.NoSteamAnswerException
import app.gameport.core.steam.session.SessionIdentity
import app.gameport.core.steam.session.SteamIdentityStore
import app.gameport.core.steam.session.SteamSession
import app.gameport.core.steam.session.SteamSessionHolder
import app.gameport.core.steam.session.StoredCredentials
import app.gameport.core.steam.session.TokenStore
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOnCallback
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.CompletableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The real repository, over sessions that never reach Steam. */
class JavaSteamAuthRepositoryTest {
    private val tokens = StoredCredentials("account", "token")
    private val identity = SessionIdentity(42, "name")
    private val opened = java.util.concurrent.CopyOnWriteArrayList<FakeSession>()
    private val store = object : TokenStore {
        @Volatile var saved: StoredCredentials? = null
        override fun load() = saved
        override fun save(credentials: StoredCredentials) { saved = credentials }
        override fun clear() { saved = null }
    }
    private lateinit var repository: JavaSteamAuthRepository

    // What the make-believe Steam does.
    private var begin: suspend () -> GuardRequest = { request() }
    private var qr: suspend (onChallengeUrl: (String) -> Unit) -> StoredCredentials = { it("challenge"); awaitCancellation() }
    private var logOn: suspend () -> SessionIdentity = { identity }

    private inner class FakeSession : SteamSession() {
        @Volatile var closed = false
        override val isAlive get() = !closed
        override suspend fun authenticateWithQr(deviceName: String, onChallengeUrl: (String) -> Unit) = qr(onChallengeUrl)
        override suspend fun resume(request: GuardRequest) = request
        override suspend fun beginWithCredentials(deviceName: String, username: String, password: String) = begin()
        override suspend fun logOn(accountName: String, refreshToken: String, deviceName: String) = this@JavaSteamAuthRepositoryTest.logOn()
        override fun disconnect() {
            closed = true
            super.disconnect()
        }
    }

    private fun request(send: suspend (String) -> Unit = {}) = object : GuardRequest {
        private var accepted = false
        override val isFree = false
        override val kind = GuardCodeKind.APP
        override val emailHint = null
        override val canApprove = false
        override val pollMs = 5L
        override suspend fun sendCode(kind: GuardCodeKind, code: String) { send(code); accepted = true }
        override suspend fun poll() = tokens.takeIf { accepted }
        override fun toString() = "DeviceCode"
    }

    @Before
    fun setUp() {
        val context = FakeContext()
        val cache = object : LibraryCacheStore {
            override fun load(accountId: Long): CachedLibrary? = null
            override fun save(accountId: Long, cache: CachedLibrary) = Unit
            override fun clear() = Unit
        }
        repository = JavaSteamAuthRepository(store, SteamSessionHolder(), cache, SteamIdentityStore(context), AchievementCache(context), DownloadRegion(context), AccountRegion(context))
        repository.logOnPausesMs = listOf(1, 1)
        repository.makeSession = { FakeSession().also(opened::add) }
    }

    private fun test(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = runBlocking { withTimeout(20_000, block) }

    private suspend inline fun <reified T : AuthState> reach(): T = repository.authState.first { it is T } as T

    private fun noJobKept() = assertNull(JavaSteamAuthRepository::class.java.getDeclaredField("signInJob").apply { isAccessible = true }.get(repository))

    @Test
    fun `a sign-in with a code ends signed in, and its job is not kept`() = test {
        val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
        assertEquals(GuardCodeKind.APP, reach<AuthState.AwaitingCode>().kind)
        repository.submitGuardCode("k7xqp")
        assertEquals(42L, reach<AuthState.SignedIn>().account.steamId)
        job.join()
        assertEquals(tokens, store.saved)
        noJobKept()
    }

    @Test
    fun `a window made again during a sign-in leaves it alone`() = test {
        // A token of an older sign-in, which would otherwise be tried on a session of its own.
        for (old in listOf(null, StoredCredentials("other", "old"))) {
            store.saved = old
            opened.clear()
            val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
            val waiting = reach<AuthState.AwaitingCode>()
            repository.resume()
            repository.restoreSession()
            assertEquals(waiting, repository.authState.value)
            assertEquals(1, opened.size)
            assertFalse(opened.single().closed)
            repository.submitGuardCode("K7XQP")
            reach<AuthState.SignedIn>()
            job.join()
            repository.signOut()
        }
    }

    @Test
    fun `a restore that fails after a sign-in has started leaves it alone`() = test {
        store.saved = StoredCredentials("other", "old")
        val failure = CompletableDeferred<SessionIdentity>()
        logOn = { failure.await() }
        val restore = launch(Dispatchers.IO) { repository.restoreSession() }
        while (opened.isEmpty()) delay(5)
        val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
        val waiting = reach<AuthState.AwaitingCode>()
        failure.completeExceptionally(NoSteamAnswerException())
        restore.join()
        assertEquals(waiting, repository.authState.value)
        assertFalse(opened.last().closed)
        logOn = { identity }
        repository.submitGuardCode("K7XQP")
        reach<AuthState.SignedIn>()
        job.join()
    }

    @Test
    fun `a second sign-in does not start over the first, whose job stays its own`() = test {
        val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
        val waiting = reach<AuthState.AwaitingCode>()
        repository.beginQrSignIn()
        assertEquals(waiting, repository.authState.value)
        assertEquals(1, opened.size)
        repository.cancelSignIn()
        job.join()
        assertEquals(AuthState.SignedOut, repository.authState.value)
        noJobKept()
    }

    @Test
    fun `both sign-ins say at once that they are on their way, and can be cancelled then`() = test {
        begin = { awaitCancellation() }
        val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
        reach<AuthState.SigningIn>()
        while (opened.isEmpty()) delay(5)
        repository.cancelSignIn()
        job.join()
        assertEquals(AuthState.SignedOut, repository.authState.value)
        assertTrue(opened.single().closed)
        assertFalse(opened.single().isPumping)
        val qr = launch(Dispatchers.IO) { repository.beginQrSignIn() }
        assertEquals("challenge", reach<AuthState.AwaitingConfirmation>().challengeUrl)
        repository.cancelSignIn()
        qr.join()
        assertEquals(AuthState.SignedOut, repository.authState.value)
        noJobKept()
    }

    @Test
    fun `a connection that is lost is said, unlike a sign-in that is left`() = test {
        begin = { throw NoSteamAnswerException() }
        repository.beginCredentialsSignIn("account", "password")
        assertEquals(AuthState.Failed(null, SignInProblem.NO_CONNECTION), repository.authState.value)
        // As Steam's library ends a request without an answer: with a cancellation.
        repository.resetSignIn()
        begin = { CompletableFuture<GuardRequest>().also { it.cancel(true) }.await() }
        repository.beginCredentialsSignIn("account", "password")
        assertEquals(AuthState.Failed(null, SignInProblem.NO_CONNECTION), repository.authState.value)
        repository.resetSignIn()
        begin = { throw AuthenticationException("refused", EResult.InvalidPassword) }
        repository.beginCredentialsSignIn("account", "password")
        assertEquals(AuthState.Failed("InvalidPassword", SignInProblem.BAD_CREDENTIALS), repository.authState.value)
        noJobKept()
    }

    @Test
    fun `a log on without an answer is tried again on a new connection, and nothing is typed again`() = test {
        for (failures in listOf(2, 4)) {
            opened.clear()
            var tries = 0
            logOn = { if (++tries <= failures) throw AuthenticationException("later", EResult.TryAnotherCM) else identity }
            val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
            reach<AuthState.AwaitingCode>()
            repository.submitGuardCode("K7XQP")
            job.join()
            if (failures > 2) {
                // Three tries failed: said, with what Steam said, and the button goes on from the sign-in Steam accepted.
                assertEquals(AuthState.Failed("TryAnotherCM", SignInProblem.NO_CONNECTION), repository.authState.value)
                assertTrue(app.gameport.core.steam.SignInLog.failed.value)
                repository.resetSignIn()
            }
            reach<AuthState.SignedIn>()
            assertEquals(failures + 1, tries)
            assertTrue(opened.dropLast(1).all { it.closed })
            while (app.gameport.core.steam.SignInLog.failed.value) delay(5)
            repository.signOut()
        }
    }

    @Test
    fun `a session Steam refuses after the code is not taken for a wrong password, and its token is not kept`() = test {
        logOn = { throw AuthenticationException("refused", EResult.InvalidPassword) }
        val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
        reach<AuthState.AwaitingCode>()
        repository.submitGuardCode("K7XQP")
        job.join()
        assertEquals(AuthState.Failed("InvalidPassword", SignInProblem.NOT_FINISHED), repository.authState.value)
        assertNull(store.saved)
        repository.resetSignIn()
        assertEquals(AuthState.SignedOut, repository.authState.value)
        val steps = app.gameport.core.steam.SignInLog.text()
        assertTrue("InvalidPassword" in steps)
        for (secret in listOf("K7XQP", "\"account\"", "42")) assertFalse(secret in steps.lines().joinToString { it.drop(24) })
    }

    @Test
    fun `a QR code goes from the first drawing to signed in, on one session`() = test {
        val refreshed = CompletableDeferred<Unit>()
        val approved = CompletableDeferred<Unit>()
        qr = { show -> show("first"); refreshed.await(); show("second"); approved.await(); tokens }
        begin = { error("the way of the name and password") }
        val job = launch(Dispatchers.IO) { repository.beginQrSignIn() }
        assertEquals(AuthState.AwaitingConfirmation("first"), reach<AuthState.AwaitingConfirmation>())
        refreshed.complete(Unit)
        repository.authState.first { it == AuthState.AwaitingConfirmation("second") }
        approved.complete(Unit)
        assertEquals(42L, reach<AuthState.SignedIn>().account.steamId)
        job.join()
        assertEquals(tokens, store.saved)
        assertEquals(1, opened.size)
        assertFalse(opened.single().closed)
        noJobKept()
    }

    /** What serves the name and password (new connections, new requests, more tries at the log on) stays out of the QR way. */
    @Test
    fun `a QR sign-in that fails ends at once, as it always did`() = test {
        qr = { it("challenge"); throw AuthenticationException("ended", EResult.Expired) }
        repository.beginQrSignIn()
        assertEquals(AuthState.Failed("Expired", SignInProblem.REQUEST_OVER), repository.authState.value)
        assertEquals(1, opened.size)
        qr = { it("challenge"); tokens }
        for ((result, problem) in listOf(EResult.TryAnotherCM to SignInProblem.NO_CONNECTION, EResult.InvalidPassword to SignInProblem.BAD_CREDENTIALS)) {
            opened.clear()
            var tries = 0
            logOn = { tries++; throw AuthenticationException("refused", result) }
            repository.beginQrSignIn()
            assertEquals(AuthState.Failed(result.name, problem), repository.authState.value)
            assertEquals(1, tries)
            assertEquals(1, opened.size)
            assertEquals(tokens, store.saved)
            repository.resetSignIn()
            assertEquals(AuthState.SignedOut, repository.authState.value)
        }
    }

    @Test
    fun `a sign-in approved on the phone leaves the code field during the log on`() = test {
        val approved = CompletableDeferred<Unit>()
        begin = {
            object : GuardRequest by request() {
                override val canApprove = true
                override suspend fun poll() = tokens.takeIf { approved.isCompleted }
            }
        }
        logOn = { awaitCancellation() }
        val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
        assertTrue(reach<AuthState.AwaitingCode>().canApprove)
        approved.complete(Unit)
        reach<AuthState.SigningIn>()
        repository.cancelSignIn()
        job.join()
    }

    @Test
    fun `cancelled after Steam accepted it, nothing is kept, while a closed window keeps it`() = test {
        logOn = { awaitCancellation() }
        for (cancel in listOf(true, false)) {
            val job = launch(Dispatchers.IO) { repository.beginCredentialsSignIn("account", "password") }
            reach<AuthState.AwaitingCode>()
            repository.submitGuardCode("K7XQP")
            while (store.saved == null) delay(5)
            if (cancel) repository.cancelSignIn() else job.cancelAndJoin()
            job.join()
            assertEquals(AuthState.SignedOut, repository.authState.value)
            assertEquals(tokens.takeIf { !cancel }, store.saved)
        }
    }

    @Test
    fun `leaving while the display name is waited for does not end signed in`() = test {
        val session = SteamSession(ownLoginId = 1)
        // Marked as connected, with no connection behind: nothing leaves.
        session.client.setIsConnected(true)
        val before = session.loggedOnAtMillis
        val end = CompletableDeferred<Result<SessionIdentity>>()
        val job = launch(Dispatchers.IO) { end.complete(runCatching { session.logOn("account", "token", "device") }) }
        while (session.loggedOnAtMillis == before && !end.isCompleted) {
            session.client.postCallback(LoggedOnCallback(EResult.OK))
            delay(20)
        }
        job.cancelAndJoin()
        assertTrue("${end.await()}", end.await().exceptionOrNull() is CancellationException)
        session.disconnect()
    }

    @Test
    fun `a closed session hands nothing out any more and does not open again`() = test {
        val session = SteamSession()
        assertTrue(session.isPumping)
        session.disconnect()
        assertFalse(session.isPumping)
        assertFalse(session.isAlive)
        assertTrue(runCatching { session.connect() }.exceptionOrNull() is NoSteamAnswerException)
    }

    private class FakeContext : ContextWrapper(null) {
        private val prefs = HashMap<String, SharedPreferences>()
        override fun getFilesDir() = File("build/no-such-folder")
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = prefs.getOrPut(name, ::preferences)

        private fun preferences(): SharedPreferences {
            val values = HashMap<String, Any?>()
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { _, method, args ->
                when {
                    method.name == "commit" -> true
                    method.name == "apply" -> null
                    method.name == "clear" -> editor.also { values.clear() }
                    method.name == "remove" -> editor.also { values.remove(args[0]) }
                    else -> editor.also { values[args[0] as String] = args[1] }
                }
            } as SharedPreferences.Editor
            return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
                if (method.name == "edit") editor else values[args[0]] ?: args[1]
            } as SharedPreferences
        }
    }
}
