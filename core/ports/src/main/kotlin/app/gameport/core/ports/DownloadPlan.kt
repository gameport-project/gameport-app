package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.PathPattern
import app.gameport.core.steam.session.DepotListing
import app.gameport.core.steam.session.SteamDepot

/**
 * What to download of a game, from what Steam says of the files of its depots. A depot Steam does not give, or whose files cannot be read, only stops the game when it can be
 * the one with the files the port cannot do without.
 */
object DownloadPlan {
    enum class Reason {
        /** Every depot was read, and none has a file for the port. */
        NOTHING_FOR_PORT,

        /** Steam refuses the depot that is needed. */
        REFUSED,

        /** The files of the depot that is needed could not be read. */
        UNREADABLE,
    }

    sealed interface Decision

    /**
     * [depots] have files for the port, [useless] have none, and [untold] could not be read: the downloader is left to try them. [notLent] are those of another app that Steam
     * does not give with this game while something is lacking. [game] is the folder of the game in the depots.
     */
    data class Take(val depots: Set<SteamDepot>, val useless: Set<SteamDepot>, val untold: Set<SteamDepot>, val notLent: Set<SteamDepot>, val game: String) : Decision

    /** [proven]: every depot was read, so what an earlier try kept of the game is of no use either. */
    data class Stop(val reason: Reason, val proven: Boolean = false) : Decision

    /**
     * [listings] is what is known of the depots of the game, and [wanted] those of them to download. For a game that is already there, [awaited] are the depots that have to be told
     * about when they do not come (null for a whole game): the key files are there, so only what is new is looked at.
     */
    fun decide(listings: Map<SteamDepot, DepotListing>, wanted: Collection<SteamDepot>, source: DataSource, proofs: List<String>, awaited: Set<Int>? = null): Decision {
        // The content with less violence is never asked for: Steam gives it in some countries only, in the place of the usual one.
        val known = listings.filterKeys { !it.lowViolence }
        val asked = wanted.filterNot { it.lowViolence }.toSet()
        val read = known.mapNotNull { (depot, listing) -> (listing as? DepotListing.Files)?.let { depot to it.files } }.toMap()
        val paths = read.values.flatten().filter { it.size > 0 }.map { it.path }
        val game = GameLayout.of(paths, source, proofs)
        val useful = if (game == null) emptySet() else DepotChoice.holding(read.filterKeys { it in asked }, source.include, game)
        val useless = asked.filter { it in read }.toSet() - useful
        val (notLent, missing) = asked.filter { it !in read }.partition { it.sharedFrom != null }
        val inGame = paths.mapNotNull { GameLayout.inGame(it, game.orEmpty()) }
        val lacking = DepotChoice.lacking(source, inGame, proofs)
        // What is lacking can be in the game these belong to.
        val toAdd = if (lacking.isEmpty()) emptySet() else notLent.toSet()
        if (awaited != null) {
            val late = missing.filter { it.id in awaited }
            return if (useful.isEmpty() && late.isNotEmpty()) Stop(reasonOf(late, listings)) else Take(useful, useless, emptySet(), toAdd, game.orEmpty())
        }
        if (useful.isEmpty()) return if (missing.isEmpty()) Stop(Reason.NOTHING_FOR_PORT, proven = notLent.isEmpty()) else Stop(reasonOf(missing, listings))
        // With a depot of another app missing too, nothing tells which one has what is lacking: what is still missing at the end is said.
        if (missing.isNotEmpty() && notLent.isEmpty() && lacksKeyFiles(source, inGame, proofs, lacking)) return Stop(reasonOf(missing, listings))
        return Take(useful, useless, missing.filter { listings[it] != DepotListing.Refused }.toSet(), toAdd, game.orEmpty())
    }

    private fun lacksKeyFiles(source: DataSource, inGame: List<String>, proofs: List<String>, lacking: List<String>): Boolean {
        val keys = proofs.filter { source.include.isEmpty() || PathPattern.anyMatches(it, source.include) }
        // With no key file to go by, each part the port reads has to be somewhere.
        if (keys.isEmpty()) return lacking.isNotEmpty()
        val here = inGame.map { it.lowercase() }.toSet()
        return keys.any { it.lowercase() !in here }
    }

    private fun reasonOf(depots: Collection<SteamDepot>, listings: Map<SteamDepot, DepotListing>) =
        if (depots.all { listings[it] == DepotListing.Refused }) Reason.REFUSED else Reason.UNREADABLE

    /** What to tell the player. [owned]: whether a licence of the account grants the game, null when that is not known. It says more than how Steam refuses a depot. */
    fun errorOf(reason: Reason, owned: Boolean?): PortError = when {
        reason == Reason.NOTHING_FOR_PORT -> PortError.NO_FILES
        owned == false || (owned == null && reason == Reason.REFUSED) -> PortError.NOT_OWNED
        else -> PortError.DOWNLOAD
    }

    /** A game that did not come, while what the player asked for goes on without it: [failed] says why. [voices]: it is there, and only its voices did not come. */
    data class Aside(val failed: PortInstallState.Failed, val voices: Boolean)

    /** What to say at the end, once everything that came is in place: [lacking] is a game that was asked for and is not whole. Null when all is well. */
    fun outcome(lacking: PortInstallState.Failed?, aside: Aside?): PortInstallState.Failed? = when {
        lacking == null -> aside?.takeIf { it.voices }?.failed
        aside == null || aside.voices || aside.failed.error in listOf(PortError.NOT_OWNED, PortError.NO_FILES) -> lacking
        // The game that has the missing file could have come: what stopped it says more.
        else -> aside.failed
    }
}
