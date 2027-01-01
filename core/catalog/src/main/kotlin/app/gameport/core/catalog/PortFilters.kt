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
    /** Keeps the ports of one of these categories ("decomp", "emulator"...). */
    val categories: Set<String> = emptySet(),
    /** Keeps the ports that ask for one of these. */
    val needs: Set<PortNeed> = emptySet(),
    /** Only the ports that can be played now: installed, with the games they need on the device. */
    val onlyReady: Boolean = false,
    /** Only the installed ports that have something newer to download. */
    val onlyUpdates: Boolean = false,
    /** Only the ports announced for this device, verified ones included. */
    val onlyForDevice: Boolean = false,
    /** Keeps the ports announced for one of these families of headsets ("meta", "pico"). */
    val families: Set<String> = emptySet(),
    /** Keeps the ports played one of these ways ("vr", "flat"). */
    val forms: Set<String> = emptySet(),
    /** Only the ports tried on this kind of device. */
    val onlyVerified: Boolean = false,
    /** Keeps the ports released this way ("released", "beta", "experimental"). */
    val statuses: Set<String> = emptySet(),
) {
    val activeCount: Int get() = categories.size + needs.size + families.size + forms.size + statuses.size + listOf(onlyReady, onlyUpdates, onlyForDevice, onlyVerified).count { it }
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

/** The family of an entry that is meant for every headset. */
private const val ANY_HEADSET = "openxr"

/** The families of headsets the ports name, in a set order: those worth a filter. */
fun List<PortEntry>.announcedFamilies(): List<String> = flatMap { entry -> entry.manifest.compat.map { it.family } }.distinct().filter { it != ANY_HEADSET }.sorted()

/** The categories the ports are in, in a set order. */
fun List<PortEntry>.presentCategories(): List<String> = map { it.manifest.category }.distinct().sorted()

/** A flat port exists, so telling VR from flat means something. */
fun List<PortEntry>.hasFlatPorts(): Boolean = any { "flat" in it.manifest.formFactors }

private fun PortManifest.announcedFor(families: Set<String>): Boolean = compat.any { it.family in families || it.family == ANY_HEADSET }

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
            (filters.categories.isEmpty() || manifest.category in filters.categories) &&
            (filters.needs.isEmpty() || manifest.need in filters.needs) &&
            (!filters.onlyUpdates || manifest.id in updated) &&
            (!filters.onlyForDevice || entry.compatibility.announcedHere) &&
            (filters.families.isEmpty() || manifest.announcedFor(filters.families)) &&
            (filters.forms.isEmpty() || manifest.formFactors.any { it in filters.forms }) &&
            (!filters.onlyVerified || entry.compatibility == Compatibility.VERIFIED) &&
            (filters.statuses.isEmpty() || manifest.status in filters.statuses)
    }
}
