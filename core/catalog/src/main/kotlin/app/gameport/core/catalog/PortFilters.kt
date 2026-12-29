package app.gameport.core.catalog

import java.text.Normalizer

/** What the player narrowed the store down to. Empty sets and a blank [query] narrow nothing. */
data class PortFilters(
    val query: String = "",
    /** Keeps the ports with a source from one of these platforms ([SourcePlatform] ids). */
    val platforms: Set<String> = emptySet(),
    val categories: Set<String> = emptySet(),
    /** Keeps the ports made for one of these brands of headset (`meta`, `pico`, `openxr`). */
    val families: Set<String> = emptySet(),
    /** Only the ports tried on this kind of device. */
    val onlyVerified: Boolean = false,
    /** Only the ports installed from here. */
    val onlyInstalled: Boolean = false,
    /** Only the ports that can be played now: installed, with the games they need on the device. */
    val onlyReady: Boolean = false,
    /** Only the covers whose games the Steam account has (the family's library included), or that are on the device already. */
    val onlyOwned: Boolean = false,
) {
    val activeCount: Int get() = platforms.size + categories.size + families.size + (if (onlyVerified) 1 else 0) + (if (onlyInstalled) 1 else 0) + (if (onlyReady) 1 else 0) + (if (onlyOwned) 1 else 0)
}

private fun String.plain(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }

/** The words a search looks into: the name, what the port says about itself, its author and where its files come from (the category has its own filter). */
private fun PortManifest.searchText(): String = buildList {
    add(name)
    addAll(summary.values)
    addAll(description.values)
    add(author)
    addAll(data?.sources.orEmpty().flatMap { it.label.values })
}.joinToString(" ").plain()

/** The ports that match every filter, in the order given. A search needs each of its words somewhere in the port. */
fun List<PortEntry>.filtered(filters: PortFilters, installed: Set<String> = emptySet()): List<PortEntry> {
    val words = filters.query.plain().split(' ').filter { it.isNotBlank() }
    return filter { entry ->
        val manifest = entry.manifest
        (words.isEmpty() || manifest.searchText().let { text -> words.all { it in text } }) &&
            (filters.platforms.isEmpty() || manifest.sourcePlatforms.any { it in filters.platforms }) &&
            (filters.families.isEmpty() || manifest.compat.any { it.family in filters.families }) &&
            (filters.categories.isEmpty() || manifest.category in filters.categories) &&
            (!filters.onlyVerified || entry.compatibility == Compatibility.VERIFIED) &&
            (!filters.onlyInstalled || manifest.id in installed)
    }
}

/** The platforms and categories the ports offer, to build the filters from what is really there. */
fun List<PortEntry>.availablePlatforms(): List<String> =
    flatMap { it.manifest.sourcePlatforms }.distinct().sortedBy { id -> SourcePlatform.ids.indexOf(id).let { if (it < 0) SourcePlatform.ids.size else it } }

fun List<PortEntry>.availableCategories(): List<String> = map { it.manifest.category }.distinct().sorted()

/** The brands of headset the ports are made for, in the order of the store. */
fun List<PortEntry>.availableFamilies(): List<String> =
    flatMap { it.manifest.compat.map { compat -> compat.family } }.distinct().sortedBy { listOf("meta", "pico", "openxr").indexOf(it).let { i -> if (i < 0) 99 else i } }
