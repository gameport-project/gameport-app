package app.gameport.core.catalog

import java.text.Normalizer

/**
 * A game a port plays, as the player thinks of it: Half-Life 2, Portal… A mod with several games is several of these, and the store can list
 * them one by one. [appId] is the Steam app, for its cover.
 */
data class PortGame(
    val port: PortManifest,
    val sourceId: String,
    val name: Localized,
    val appId: Int,
    val platform: String,
)

/** The games of this port that come from Steam. A file or a folder the player brings is not a game of the store. */
val PortManifest.games: List<PortGame>
    get() = data?.sources.orEmpty().filter { it.type == "steam" && (it.appId ?: 0) > 0 }
        .map { PortGame(this, it.id, it.label, it.appId!!, it.platform) }

private fun String.plain(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")

/**
 * One cover of the store. A port that plays one game, or none the store can show, is one item, with the cover of the port. A port with several
 * games is one item per game, each with the cover of its game, so each is found and shown on its own.
 */
data class StoreItem(val entry: PortEntry, val game: PortGame?) {
    val key: String get() = entry.manifest.id + "/" + game?.sourceId.orEmpty()
}

/**
 * What the store lists for [ports] under [filters]. A search looks at the name of the port and at the names of all its games, so Half-Life,
 * Portal, Source or SourceVR all find the same port, and a game of a port with several is listed on its own.
 */
fun List<PortEntry>.storeItems(filters: PortFilters, installed: Set<String> = emptySet(), isReady: (StoreItem) -> Boolean = { true }, isOwned: (StoreItem) -> Boolean = { true }): List<StoreItem> {
    val words = filters.query.plain().split(' ').filter { it.isNotBlank() }
    return filtered(filters.copy(query = ""), installed).flatMap { entry ->
        val games = entry.manifest.games
        val items = if (games.size > 1) games.map { StoreItem(entry, it) } else listOf(StoreItem(entry, null))
        // Every item of a port answers to the port and to all its games, but a split item is not shown for a word that only another game has.
        items.filter { item ->
            val own = if (item.game != null) item.game.name.values else games.flatMap { it.name.values }
            val text = (own + entry.manifest.name + entry.manifest.id).joinToString(" ").plain()
            words.all { it in text } && (!filters.onlyReady || isReady(item)) && (!filters.onlyOwned || isOwned(item))
        }
    }
}

/**
 * The Steam sources a page of this port needs to play: the game it is about and what that requires, else the required ones, and the only game
 * of a port that has one.
 */
fun PortManifest.neededSteam(game: String?): Set<String> {
    val data = data ?: return emptySet()
    val steam = data.sources.filter { it.type == "steam" }
    val chosen = game?.let { setOf(it) } ?: if (steam.size == 1) setOf(steam.single().id) else emptySet()
    return SourceSelections.resolve(data, chosen).taken.filter { id -> steam.any { it.id == id } }.toSet()
}

/**
 * The game an install of [chosen] sources is about, for a port that plays several: the one that no other chosen game requires (Portal, when
 * Half-Life 2 comes with it). Null for a port with one game or none, and when nothing was chosen.
 */
fun PortManifest.primaryGame(chosen: Set<String>): PortGame? {
    val all = games
    if (all.size < 2 || chosen.isEmpty()) return null
    val needed = data?.sources.orEmpty().filter { it.id in chosen }.flatMap { it.requires }.toSet()
    return all.firstOrNull { it.sourceId in chosen && it.sourceId !in needed }
}
