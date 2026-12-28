package app.gameport.core.steam.session

import app.gameport.core.model.GuardCodeKind
import `in`.dragonbra.javasteam.base.ClientMsgProtobuf
import `in`.dragonbra.javasteam.base.PacketClientMsgProtobuf
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_AllowedConfirmation
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_BeginAuthSessionViaCredentials_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_UpdateAuthSessionWithSteamGuardCode_Request
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_UpdateAuthSessionWithSteamGuardCode_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.EAuthSessionGuardType
import `in`.dragonbra.javasteam.steam.CMClient
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import `in`.dragonbra.javasteam.steam.authentication.CredentialsAuthSession
import `in`.dragonbra.javasteam.steam.authentication.IAuthenticator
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

    private val deviceCode = EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceCode
    private val emailCode = EAuthSessionGuardType.k_EAuthSessionGuardType_EmailCode
    private val approval = EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceConfirmation

    @Test
    fun `the code is sent as the type Steam allows`() = runBlocking {
        for ((type, kind) in listOf(deviceCode to GuardCodeKind.APP, emailCode to GuardCodeKind.EMAIL)) {
            val request = LibraryGuardRequest(session(steam(EResult.OK), null, type))
            assertEquals(kind, request.kind)
            withTimeout(5_000) { request.sendCode(kind, "K7XQP") }
            assertEquals(type, sent.last().codeType)
            assertEquals("K7XQP", sent.last().code)
            assertEquals(7L, sent.last().clientId)
        }
    }

    @Test
    fun `an account with the mobile app has the code and the approval`() {
        val request = LibraryGuardRequest(session(steam(), null, deviceCode, approval))
        assertEquals(GuardCodeKind.APP, request.kind)
        assertTrue(request.canApprove)
        assertNull(request.emailHint)
        assertEquals("mail.example", LibraryGuardRequest(session(steam(), null, emailCode)).emailHint)
    }

    @Test
    fun `the result of Steam comes through`() = runBlocking {
        val request = LibraryGuardRequest(session(steam(EResult.RateLimitExceeded), null, deviceCode))
        val error = runCatching { withTimeout(5_000) { request.sendCode(GuardCodeKind.APP, "K7XQP") } }.exceptionOrNull()
        assertEquals(EResult.RateLimitExceeded, (error as AuthenticationException).result)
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
