package app.gameport.core.steam.session

import com.google.protobuf.ByteString
import com.google.protobuf.GeneratedMessage
import `in`.dragonbra.javasteam.base.ClientMsgProtobuf
import `in`.dragonbra.javasteam.base.PacketClientMsgProtobuf
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.enums.EOSType
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_AllowedConfirmation
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_BeginAuthSessionViaQR_Request
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_BeginAuthSessionViaQR_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_PollAuthSessionStatus_Request
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_PollAuthSessionStatus_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.EAuthSessionGuardType
import `in`.dragonbra.javasteam.steam.authentication.AuthenticationException
import `in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.callback.ServiceMethodResponse
import `in`.dragonbra.javasteam.util.IDebugNetworkListener
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

/** The sign-in with a QR code through Steam's own library, which does the waiting, with a make-believe Steam behind it: nothing leaves. */
class QrSignInTest {
    private val begun = CopyOnWriteArrayList<CAuthentication_BeginAuthSessionViaQR_Request>()
    private val looks = CopyOnWriteArrayList<Long>()

    /** A session whose Steam answers the request for a code, then each look with the next of [polls]. */
    private fun session(vararg polls: Pair<EResult, CAuthentication_PollAuthSessionStatus_Response.Builder>): SteamSession {
        val session = SteamSession()
        session.client.setIsConnected(true)
        val left = ArrayDeque(polls.toList())
        session.client.debugNetworkListener = object : IDebugNetworkListener {
            override fun onIncomingNetworkMessage(msgType: EMsg, data: ByteArray) = Unit
            override fun onOutgoingNetworkMessage(msgType: EMsg, data: ByteArray) {
                val packet = PacketClientMsgProtobuf(msgType, data)
                val poll = ClientMsgProtobuf<CAuthentication_PollAuthSessionStatus_Request.Builder>(CAuthentication_PollAuthSessionStatus_Request::class.java, packet)
                if (poll.protoHeader.targetJobName.startsWith("Authentication.PollAuthSessionStatus")) {
                    looks += poll.body.clientId
                    val (result, body) = left.removeFirst()
                    val answer = ClientMsgProtobuf<CAuthentication_PollAuthSessionStatus_Response.Builder>(CAuthentication_PollAuthSessionStatus_Response::class.java, EMsg.ServiceMethodResponse)
                    answer.body.mergeFrom(body.build())
                    answer(session, answer, poll.sourceJobID, result, CAuthentication_PollAuthSessionStatus_Response::class.java)
                } else {
                    val begin = ClientMsgProtobuf<CAuthentication_BeginAuthSessionViaQR_Request.Builder>(CAuthentication_BeginAuthSessionViaQR_Request::class.java, packet)
                    begun += begin.body.build()
                    val answer = ClientMsgProtobuf<CAuthentication_BeginAuthSessionViaQR_Response.Builder>(CAuthentication_BeginAuthSessionViaQR_Response::class.java, EMsg.ServiceMethodResponse)
                    answer.body.setClientId(7).setRequestId(ByteString.copyFromUtf8("request")).setChallengeUrl("first").setInterval(5f)
                        .addAllowedConfirmations(CAuthentication_AllowedConfirmation.newBuilder().setConfirmationType(EAuthSessionGuardType.k_EAuthSessionGuardType_DeviceConfirmation))
                    answer(session, answer, begin.sourceJobID, EResult.OK, CAuthentication_BeginAuthSessionViaQR_Response::class.java)
                }
            }
        }
        return session
    }

    private fun <B : GeneratedMessage.Builder<B>> answer(session: SteamSession, answer: ClientMsgProtobuf<B>, job: `in`.dragonbra.javasteam.types.JobID, result: EResult, type: Class<out com.google.protobuf.AbstractMessage>) {
        answer.targetJobID = job
        answer.protoHeader.eresult = result.code()
        val packet = PacketClientMsgProtobuf(EMsg.ServiceMethodResponse, answer.serialize())
        // The library notes the request just after it sent it: the answer comes a little later, as from a network.
        thread {
            Thread.sleep(50)
            session.client.postCallback(ServiceMethodResponse<B>(type, packet))
        }
    }

    private fun poll() = CAuthentication_PollAuthSessionStatus_Response.newBuilder()

    @Test
    fun `the library waits for the scan, and tells a refreshed code`() = runBlocking {
        val session = session(EResult.OK to poll(), EResult.OK to poll().setNewClientId(8).setNewChallengeUrl("second"), EResult.OK to poll().setAccountName("account").setRefreshToken("token"))
        val shown = CopyOnWriteArrayList<String>()
        // Well under the 5 seconds a look of the way by name and password: it is the library that looks.
        val result = withTimeout(4_000) { session.authenticateWithQr("device", shown::add) }
        assertEquals(StoredCredentials("account", "token"), result)
        assertEquals(listOf("first", "second"), shown)
        assertEquals(listOf(7L, 7L, 8L), looks)
        assertEquals("device", begun.single().deviceDetails.deviceFriendlyName)
        assertEquals(EOSType.AndroidUnknown.code(), begun.single().deviceDetails.osType)
        assertEquals("Client", begun.single().websiteId)
        session.disconnect()
    }

    @Test
    fun `a request that ends stops the wait at once, without a new one`() = runBlocking {
        val session = session(EResult.OK to poll(), EResult.Expired to poll())
        val error = withTimeout(4_000) { runCatching { session.authenticateWithQr("device") {} }.exceptionOrNull() }
        assertEquals(EResult.Expired, (error as AuthenticationException).result)
        assertEquals(1, begun.size)
        assertEquals(2, looks.size)
        session.disconnect()
    }
}
