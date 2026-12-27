package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamOnlineTest {
    /** The table as the hook writes it (SteamCalls.render), for calls made in this order. The shim keeps 63 characters of each. */
    private fun table(vararg calls: String) = "Calls the game made to Steam through the stand-in of GamePort, in the order each was first made.\n\n" +
        calls.joinToString("") { "     12x  +   0.8 s  + 867.6 s  ${it.take(63)}\n" }

    private fun codes(vararg calls: String) = SteamOnline.of(table(*calls))?.toList()

    @Test
    fun `a real call of each function is a yes`() {
        for (call in listOf("RequestLobbyList", "CreateLobby type: %i max_members: %i", "JoinLobby %llu")) assertEquals(call, listOf("lobby"), codes(call))
        for (call in listOf(
            "Steam_Networking_Sockets::ConnectP2P %i", "Steam_Networking_Sockets::ConnectP2PCustomSignaling (013)", "Steam_Networking_Sockets::ConnectBySteamID", "Steam_Networking_Sockets::ConnectToHostedDedicatedServer",
            "Steam_Networking_Sockets::CreateListenSocketP2P %i", "Steam_Networking_Sockets::CreateHostedDedicatedServerListenSocket old %i",
            "Steam_Networking_Messages::SendMessageToUser %llu", "Steam_Networking_Messages::AcceptSessionWithUser",
        )) assertEquals(call, listOf("sockets"), codes(call))
        for (call in listOf("Steam_Networking::SendP2PPacket len %u sendtype: %u channel: %u to:", "Steam_Networking::SendP2PPacket old")) assertEquals(call, listOf("p2p"), codes(call))
        assertEquals(listOf("lobby", "sockets", "p2p"), codes("Steam_Networking::SendP2PPacket old", "Steam_Networking_Sockets::ConnectP2P %i", "JoinLobby %llu"))
    }

    @Test
    fun `an interface, a preparation, a poll or a line of the stand-in itself is not`() {
        assertEquals(
            emptyList<String>(),
            codes(
                "Steam_Client::GetISteamMatchmaking %s", "Steam_Client::GetISteamNetworkingSockets", "Steam_Networking_Utils::InitRelayNetworkAccess", "Steam_Networking_Sockets::InitAuthentication",
                "Steam_Networking::IsP2PPacketAvailable channel: %i", "Steam_Networking::ReadP2PPacket %u %i", "Steam_Networking::AllowP2PPacketRelay %u", "Steam_Networking_Sockets::CreatePollGroup",
                "Steam_Networking_Sockets::ReceiveMessagesOnPollGroup %u %i", "Steam_Networking_Messages::ReceiveMessagesOnChannel", "Steam_Networking_Sockets::CreateSocketPair %u %p %p",
                "Steam_Networking_Sockets::CloseConnection %u", "AddRequestLobbyListStringFilter %s %s %i", "Searching for lobbies %zu", "steam_matchmaking_run_every_runcb", "LOBBY MESSAGE: JOIN",
                "Resend join lobby", "Steam_Networking: got msg from: %llu to: %llu size %zu type %u | me", "Steam_Networking_Sockets: got data len %u, num %u on connection %u",
            ),
        )
    }

    @Test
    fun `a connection straight to an address, or that does not say how it goes, is not Steam's network`() {
        assertEquals(
            emptyList<String>(),
            codes(
                "Steam_Networking_Sockets::ConnectByIPAddress %X", "Steam_Networking_Sockets::ConnectByIPAddress old", "Steam_Networking_Sockets::ConnectByIPv4Address", "Steam_Networking_Sockets::CreateListenSocketIP",
                "Steam_Networking_Sockets::CreateListenSocketIP old1", "Steam_Networking_Sockets::CreateListenSocket %i %u %u", "Steam_Networking_Sockets::AcceptConnection %u",
                "Steam_Networking_Sockets::SendMessageToConnection %u, len %u, flags %i",
            ),
        )
    }

    @Test
    fun `the table of the run before is never read`() {
        val before = "== The run before this one: the table it left in its file ==\n" + table("JoinLobby %llu")
        assertNull(SteamOnline.of(before))
        assertNull(SteamOnline.of(""))
        assertEquals(emptySet<String>(), SteamOnline.of(table("Steam_User::GetSteamID") + "\n\n" + before))
    }

    @Test
    fun `a run keeps what its last table shows, and a table that is not there yet takes nothing away`() {
        val run = RunChoices(7, "a.game", 10, 1_000).withSteamCalls(table("JoinLobby %llu"))
        assertEquals(setOf("lobby"), run.steamOnline)
        assertEquals(run, run.withSteamCalls(""))
        assertEquals(setOf("lobby", "p2p"), run.withSteamCalls(table("JoinLobby %llu", "Steam_Networking::SendP2PPacket old")).steamOnline)
        assertEquals(run, RunChoicesBook.fromJson(RunChoicesBook(listOf(run)).toJson()).of(10))
        // The process started again to send the saves has no run of its own in the book: it changes no other run.
        val book = RunChoicesBook(listOf(run))
        assertEquals(book, book.changed(11) { it.withSteamCalls(table("Steam_Networking::SendP2PPacket old")) })
    }

    @Test
    fun `an answer carries the codes, and no field when there is none`() {
        val vote = VoteMessage(1, Verdict.WORKS, "0.12.0", "quest", "0123456789abcdef0123456789abcdef")
        assertFalse(vote.toJson().contains("steamOnline"))
        assertTrue(vote.copy(steamOnline = setOf("lobby", "sockets")).toJson().contains("\"steamOnline\":[\"lobby\",\"sockets\"]"))
    }
}
