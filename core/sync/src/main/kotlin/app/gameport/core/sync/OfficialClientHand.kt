package app.gameport.core.sync

/**
 * The games where Valve's own Steam client has the hand: it runs in the game and tells Steam that it is played. Anything GamePort asks of Steam that first declares the game (its time, a
 * session, web or encrypted ticket) would make the account play twice. Empty for a player who never turned the option on, and a game whose client failed is taken out of it.
 */
internal class OfficialClientHand {
    private val games = mutableSetOf<String>()

    /** True when that changes something. */
    @Synchronized
    fun set(packageName: String, itself: Boolean): Boolean = if (itself) games.add(packageName) else games.remove(packageName)

    @Synchronized
    fun has(packageName: String): Boolean = packageName in games

    /** Whether GamePort may ask Steam for a ticket for the game, of any kind. [playsWithout]: the player chose to play this run without one. */
    fun ticketAllowed(packageName: String, playsWithout: Boolean): Boolean = !has(packageName) && !playsWithout
}
