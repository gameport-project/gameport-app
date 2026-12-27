package app.gameport.core.model

/**
 * Which of Steam's own online functions a game used in a run, read from the table of its calls that the Steam stand-in keeps (steam-calls.txt): the few codes the relay knows. Only a yes is
 * ever said: a function that was not seen may still be one the game has. Nothing of what the game asked is read, only that it asked.
 */
object SteamOnline {
    /** The game searched, created or joined a lobby. */
    const val LOBBY = "lobby"

    /** The game used Steam's network: a connection or a listening socket that goes through it, or a message. Never a connection straight to an address, which needs nothing of Steam. */
    const val SOCKETS = "sockets"

    /** The game sent packets the old way. */
    const val P2P = "p2p"

    /**
     * The calls that are a yes, as the stand-in writes them (its matchmaking calls carry no interface name). What a game does without playing online is not here: getting an interface, preparing
     * the network, asking whether a packet came, filters, and the pair of connections a game can open to itself. Nor what does not say whether Steam's network carries it: accepting a
     * connection, or a message on one (the connection or the listening socket behind it is counted), and the oldest listening socket, which takes both kinds.
     * The stand-in keeps the first 63 characters of a call: CreateHostedDedicatedServerListenSocket is written cut.
     */
    private val CALLS = listOf(
        LOBBY to Regex("(?:RequestLobbyList|CreateLobby|JoinLobby)(?: .*)?"),
        SOCKETS to Regex("Steam_Networking_Sockets::(?:Connect(?:P2P|BySteamID|ToHostedDedicatedServer)|CreateListenSocketP2P|CreateHostedDedicatedServer).*"),
        SOCKETS to Regex("Steam_Networking_Messages::(?:SendMessageToUser|AcceptSessionWithUser).*"),
        P2P to Regex("Steam_Networking::SendP2PPacket(?: .*)?"),
    )

    /** One line of the table: how many times, first and last moment, and the call. */
    private val LINE = Regex("""(?m)^ *\d+x +\+ *[\d.]+ s +\+ *[\d.]+ s {2}(.+)$""")

    /** What comes after this in the text is the table of an earlier run: never read. */
    private const val EARLIER_RUN = "== The run before this one"

    /** The codes of what the run shows in [table], in a fixed order, or null when the table of this run is not there yet (nothing is known, which is not the same as nothing seen). */
    fun of(table: String): Set<String>? {
        val calls = LINE.findAll(table.substringBefore(EARLIER_RUN)).map { it.groupValues[1] }.toList()
        if (calls.isEmpty()) return null
        return CALLS.filter { (_, call) -> calls.any(call::matches) }.mapTo(LinkedHashSet()) { it.first }
    }
}
