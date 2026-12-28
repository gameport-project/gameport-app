package app.gameport.core.steam.session

import app.gameport.core.model.GuardCodeKind
import com.google.protobuf.ByteString
import `in`.dragonbra.javasteam.base.ClientMsgProtobuf
import `in`.dragonbra.javasteam.base.PacketClientMsgProtobuf
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_AllowedConfirmation
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_BeginAuthSessionViaCredentials_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_PollAuthSessionStatus_Request
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_PollAuthSessionStatus_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_UpdateAuthSessionWithSteamGuardCode_Request
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_UpdateAuthSessionWithSteamGuardCode_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.EAuthSessionGuardType
import `in`.dragonbra.javasteam.steam.CMClient
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import `in`.dragonbra.javasteam.steam.authentication.CredentialsAuthSession
import `in`.dragonbra.javasteam.steam.authentication.IAuthenticator
import `in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages
import `in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.callback.ServiceMethodResponse
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import `in`.dragonbra.javasteam.util.IDebugNetworkListener
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Steam's own library with a make-believe Steam behind it: what it sends is read, and answered with a result, without any network. */
class LibraryGuardRequestTest {
    private val sent = mutableListOf<CAuthentication_UpdateAuthSessionWithSteamGuardCode_Request>()

    private fun steam(vararg answers: EResult): SteamClient {
        val client = SteamClient()
        // Marked as connected, with no connection behind: nothing leaves.
        CMClient::class.java.getDeclaredField("isConnected").apply { isAccessible = true }.set(client, true)
        val left = ArrayDeque(answers.toList())
        client.debugNetworkListener = object : IDebugNetworkListener {
            override fun onIncomingNetworkMessage(msgType: EMsg, data: ByteArray) = Unit
            override fun onOutgoingNetworkMessage(msgType: EMsg, data: ByteArray) {
                val message = ClientMsgProtobuf<CAuthentication_UpdateAuthSessionWithSteamGuardCode_Request.Builder>(
                    CAuthentication_UpdateAuthSessionWithSteamGuardCode_Request::class.java, PacketClientMsgProtobuf(msgType, data),
                )
                sent += message.body.build()
                val result = left.removeFirstOrNull() ?: return
                val answer = ClientMsgProtobuf<CAuthentication_UpdateAuthSessionWithSteamGuardCode_Response.Builder>(
                    CAuthentication_UpdateAuthSessionWithSteamGuardCode_Response::class.java, EMsg.ServiceMethodResponse,
                )
                answer.targetJobID = message.sourceJobID
                answer.protoHeader.eresult = result.code()
                val packet = PacketClientMsgProtobuf(EMsg.ServiceMethodResponse, answer.serialize())
                // The library notes the request just after it sent it: the answer comes a little later, as from a network.
                thread {
                    Thread.sleep(50)
                    client.postCallback(ServiceMethodResponse<CAuthentication_UpdateAuthSessionWithSteamGuardCode_Response.Builder>(CAuthentication_UpdateAuthSessionWithSteamGuardCode_Response::class.java, packet))
                }
            }
        }
        return client
    }

    private fun session(client: SteamClient, authenticator: IAuthenticator?, vararg types: EAuthSessionGuardType) = CredentialsAuthSession(
        client.authentication,
        authenticator,
        CAuthentication_BeginAuthSessionViaCredentials_Response.newBuilder().setClientId(7).setSteamid(1).setInterval(5f)
            .addAllAllowedConfirmations(types.map { CAuthentication_AllowedConfirmation.newBuilder().setConfirmationType(it).setAssociatedMessage("mail.example").build() }),
    )

    private fun library(session: CredentialsAuthSession, client: SteamClient = SteamClient()) = LibraryGuardRequest(session, client.getHandler(SteamUnifiedMessages::class.java)!!)

    private val deviceCode = EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceCode
    private val emailCode = EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode
    private val approval = EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceConfirmation

    @Test
    fun `the code is sent as the type Steam allows`() = runBlocking {
        for ((type, kind) in listOf(deviceCode to GuardCodeKind.APP, emailCode to GuardCodeKind.EMAIL)) {
            val request = library(session(steam(EResult.OK), null, type))
            assertEquals(kind, request.kind)
            withTimeout(5_000) { request.sendCode(kind, "K7XQP") }
            assertEquals(type, sent.last().codeType)
            assertEquals("K7XQP", sent.last().code)
            assertEquals(7L, sent.last().clientId)
        }
    }

    @Test
    fun `an account with the mobile app has the code and the approval`() {
        val request = library(session(steam(), null, deviceCode, approval))
        assertEquals(GuardCodeKind.APP, request.kind)
        assertTrue(request.canApprove)
        assertNull(request.emailHint)
        assertEquals("mail.example", library(session(steam(), null, emailCode)).emailHint)
    }

    @Test
    fun `the result of Steam comes through`() = runBlocking {
        val request = library(session(steam(EResult.RateLimitExceeded), null, deviceCode))
        val error = runCatching { withTimeout(5_000) { request.sendCode(GuardCodeKind.APP, "K7XQP") } }.exceptionOrNull()
        assertEquals(EResult.RateLimitExceeded, (error as AuthenticationException).result)
    }

    @Test
    fun `a request goes on over another connection, for the same account`() = runBlocking {
        val moved = library(session(steam(), null, deviceCode, approval)).on(steam(EResult.OK)) { true }
        assertEquals(GuardCodeKind.APP, moved.kind)
        assertTrue(moved.canApprove)
        withTimeout(5_000) { moved.sendCode(GuardCodeKind.APP, "K7XQP") }
        assertEquals(7L, sent.last().clientId)
        assertEquals(1L, sent.last().steamid)
        assertEquals(5_000L, moved.pollMs)
    }

    /** What Steam says to a look at the request: the names it gives the request from then on, the token, and the result when it ends it. */
    @Test
    fun `a look at the request takes what Steam changed and what it gives`() = runBlocking {
        val asked = mutableListOf<CAuthentication_PollAuthSessionStatus_Request>()
        val answers = ArrayDeque(listOf(
            EResult.OK to CAuthentication_PollAuthSessionStatus_Response.newBuilder().setNewClientId(8).setHadRemoteInteraction(true).setAgreementSessionUrl("agreement"),
            EResult.OK to CAuthentication_PollAuthSessionStatus_Response.newBuilder().setAccountName("account").setRefreshToken("token"),
            EResult.Expired to CAuthentication_PollAuthSessionStatus_Response.newBuilder(),
            EResult.TryAnotherCM to CAuthentication_PollAuthSessionStatus_Response.newBuilder(),
        ))
        val client = SteamClient()
        client.setIsConnected(true)
        client.debugNetworkListener = object : IDebugNetworkListener {
            override fun onIncomingNetworkMessage(msgType: EMsg, data: ByteArray) = Unit
            override fun onOutgoingNetworkMessage(msgType: EMsg, data: ByteArray) {
                val message = ClientMsgProtobuf<CAuthentication_PollAuthSessionStatus_Request.Builder>(CAuthentication_PollAuthSessionStatus_Request::class.java, PacketClientMsgProtobuf(msgType, data))
                asked += message.body.build()
                val (result, body) = answers.removeFirst()
                val answer = ClientMsgProtobuf<CAuthentication_PollAuthSessionStatus_Response.Builder>(CAuthentication_PollAuthSessionStatus_Response::class.java, EMsg.ServiceMethodResponse)
                answer.body.mergeFrom(body.build())
                answer.targetJobID = message.sourceJobID
                answer.protoHeader.eresult = result.code()
                val packet = PacketClientMsgProtobuf(EMsg.ServiceMethodResponse, answer.serialize())
                thread {
                    Thread.sleep(50)
                    client.postCallback(ServiceMethodResponse<CAuthentication_PollAuthSessionStatus_Response.Builder>(CAuthentication_PollAuthSessionStatus_Response::class.java, packet))
                }
            }
        }
        val credentials = CredentialsAuthSession(client.authentication, null, CAuthentication_BeginAuthSessionViaCredentials_Response.newBuilder().setClientId(7).setRequestId(ByteString.copyFromUtf8("request")).setInterval(5f)
            .addAllowedConfirmations(CAuthentication_AllowedConfirmation.newBuilder().setConfirmationType(approval)))
        val logs = mutableListOf<String>()
        val request = LibraryGuardRequest(credentials, client.getHandler(SteamUnifiedMessages::class.java)!!, logs::add)
        withTimeout(10_000) {
            assertNull(request.poll())
            assertTrue(request.asksAgreement)
            assertEquals(2, logs.size)
            // The names given last are the ones used next, on another connection too.
            val moved = request.on(client) { true }
            assertEquals(StoredCredentials("account", "token"), moved.poll())
            assertEquals(EResult.Expired, (runCatching { moved.poll() }.exceptionOrNull() as AuthenticationException).result)
            assertEquals(EResult.TryAnotherCM, (runCatching { moved.poll() }.exceptionOrNull() as NoSteamAnswerException).result)
        }
        assertEquals(listOf(7L, 8L, 8L, 8L), asked.map { it.clientId })
        assertTrue(asked.all { it.requestId.toStringUtf8() == "request" })
    }

    /** Why [GuardSignIn] does not leave this to the library: after one wrong code, "too many attempts" and "the request has ended" are both told as a wrong code, for ever. */
    @Test
    fun `the library tells every refusal after a wrong code as a wrong code`() = runBlocking {
        val told = mutableListOf<Boolean>()
        val authenticator = object : IAuthenticator {
            override fun getDeviceCode(previousCodeWasIncorrect: Boolean): CompletableFuture<String> {
                told += previousCodeWasIncorrect
                return if (told.size <= 3) CompletableFuture.completedFuture("K7XQP") else CompletableFuture()
            }
            override fun getEmailCode(email: String?, previousCodeWasIncorrect: Boolean) = CompletableFuture<String>()
            override fun acceptDeviceConfirmation(): CompletableFuture<Boolean> = CompletableFuture.completedFuture(false)
        }
        val waiting = session(steam(EResult.TwoFactorCodeMismatch, EResult.RateLimitExceeded, EResult.Expired), authenticator, deviceCode).pollingWaitForResult()
        withTimeoutOrNull(5_000) { while (told.size < 4) kotlinx.coroutines.delay(20) }
        assertEquals(listOf(false, true, true, true), told)
        waiting.cancel(true)
        Unit
    }
}
