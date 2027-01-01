package app.gameport.core.catalog

import java.text.Normalizer

/**
 * What a port takes before it can be played, one answer for each port: nothing besides its own app, a game of Steam whose files GamePort fetches by itself, or a file or
 * folder the player has to put on the device (a ROM, the data of a game bought elsewhere).
 */
enum class PortNeed { NOTHING, STEAM_GAME, OWN_FILE }

/** What the player narrowed the store down to, on top of the tabs. Empty sets and a blank [query] narrow nothing. */
data class PortFilters(
    val query: String = "",
    /** Keeps the ports that ask for one of these. */
    val needs: Set<PortNeed> = emptySet(),
    /** Only the ports that can be played now: installed, with the games they need on the device. */
    val onlyReady: Boolean = false,
    /** Only the installed ports that have something newer to download. */
    val onlyUpdates: Boolean = false,
    /** Only the ports announced for this device, verified ones included. */
    val onlyForDevice: Boolean = false,
    /** Only the ports tried on this kind of device. */
    val onlyVerified: Boolean = false,
    /** Only the ports released as finished: no beta, nothing experimental. */
    val onlyStable: Boolean = false,
) {
    val activeCount: Int get() = needs.size + listOf(onlyReady, onlyUpdates, onlyForDevice, onlyVerified, onlyStable).count { it }
}

/** Nothing to bring: no source the port cannot do without, and no choice to make between sources. */
val PortManifest.needsNothing: Boolean get() = data == null || (data.anyOf.isEmpty() && data.sources.none { it.required })

/** A game of Steam is enough when no file of the player is required and, where there is a choice between sources, Steam is one of them. */
val PortManifest.need: PortNeed
    get() {
        if (needsNothing) return PortNeed.NOTHING
        val sources = data?.sources.orEmpty()
        val choice = sources.filter { it.id in data?.anyOf.orEmpty() }
        val steamIsEnough = sources.none { it.required && it.type != "steam" && it.id !in data?.anyOf.orEmpty() } && (choice.isEmpty() || choice.any { it.type == "steam" })
        return if (steamIsEnough) PortNeed.STEAM_GAME else PortNeed.OWN_FILE
    }

private fun String.plain(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }

/** The port names this device, or its family without naming models. */
val Compatibility.announcedHere: Boolean get() = this == Compatibility.VERIFIED || this == Compatibility.ANNOUNCED

/** The words a search looks into: the name, what the port says about itself, its author and where its files come from (the category has its own filter). */
private fun PortManifest.searchText(): String = buildList {
    add(name)
    addAll(summary.values)
    addAll(description.values)
    add(author)
    addAll(data?.sources.orEmpty().flatMap { it.label.values })
}.joinToString(" ").plain()

/** The ports that match every filter, in the order given. A search needs each of its words somewhere in the port. */
fun List<PortEntry>.filtered(filters: PortFilters, updated: Set<String> = emptySet()): List<PortEntry> {
    val words = filters.query.plain().split(' ').filter { it.isNotBlank() }
    return filter { entry ->
        val manifest = entry.manifest
        (words.isEmpty() || manifest.searchText().let { text -> words.all { it in text } }) &&
            (filters.needs.isEmpty() || manifest.need in filters.needs) &&
            (!filters.onlyUpdates || manifest.id in updated) &&
            (!filters.onlyForDevice || entry.compatibility.announcedHere) &&
            (!filters.onlyVerified || entry.compatibility == Compatibility.VERIFIED) &&
            (!filters.onlyStable || manifest.status == "released")
    }
}
