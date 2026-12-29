package app.gameport.core.ports

import app.gameport.core.catalog.DataSource
import app.gameport.core.catalog.PathPattern
import app.gameport.core.steam.session.DepotFile
import app.gameport.core.steam.session.SteamDepot

/** Which depots of a game to take for the language of the player. */
object DepotChoice {
    /**
     * The language to take the language depots in: the one [chosen], when the game has it. Otherwise English when it has a depot of its own: some games keep everything
     * in their language depots (Mafia), and would come almost empty without one. Null when the base of the game is enough.
     */
    fun language(depots: List<SteamDepot>, chosen: String?): String? {
        val offered = depots.mapNotNull { it.language }.toSet()
        return chosen?.takeIf { it in offered } ?: "english".takeIf { it in offered }
    }

    /**
     * The patterns of [source] whose files are not all in [paths], those of its own depots as the game lays them out: the ones nothing matches, and the ones that a missing
     * file of [proofs] is under. Counter-Strike has a few files of `valve`, and the game itself is in a depot of Half-Life.
     */
    fun lacking(source: DataSource, paths: Collection<String>, proofs: List<String>): List<String> {
        val here = paths.map { it.lowercase() }.toSet()
        val missing = proofs.filter { it.lowercase() !in here }
        return source.include.filter { pattern -> PathPattern.regexOf(pattern).let { regex -> paths.none(regex::matches) } || missing.any { PathPattern.matches(it, pattern) } }
    }

    /** The depots of [listed] with a file that one of [patterns] keeps. [game]: the folder of the game in them. */
    fun holding(listed: Map<SteamDepot, List<DepotFile>?>, patterns: List<String>, game: String): Set<SteamDepot> {
        val regexes = patterns.map(PathPattern::regexOf)
        return listed.filterValues { files -> files.orEmpty().any { file -> file.size > 0 && GameLayout.inGame(file.path, game)?.let { path -> patterns.isEmpty() || regexes.any { it.matches(path) } } == true } }.keys
    }

    /**
     * The depots a manifest names ([hints]), with those of [language]: a depot named in another language stands for the one of the player, and one with less
     * violence is left out. Null when one is not found, or when nothing is left.
     */
    fun hinted(depots: List<SteamDepot>, hints: List<Int>, language: String?): List<SteamDepot>? {
        if (hints.isEmpty()) return null
        val found = depots.filter { it.id in hints }
        if (found.size != hints.toSet().size) return null
        val named = found.filterNot { it.lowViolence }.ifEmpty { return null }
        val spoken = depots.filter { !it.lowViolence && it.sharedFrom == null && it.language != null && it.language == language }
        return if (spoken.isEmpty()) named else named.filter { it.language == null || it.language == language } + spoken.filter { it.id !in hints }
    }
}
