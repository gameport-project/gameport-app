package app.gameport.feature.ports

import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.SourcePlatform
import app.gameport.core.catalog.StoreItem

/** The tabs of the store of ports. The consoles stand between [STEAM] and [EMULATORS], each by its platform id. */
internal object PortTab {
    const val ALL = "all"
    const val INSTALLED = "installed"
    const val STEAM = "steam"
    const val EMULATORS = "emulators"

    /** Every computer, whatever the shop the game comes from. */
    const val PC = "pc"

    /** The ports that ask for no file: a row of [ALL] with a list of its own, not a tab. */
    const val FREE = "free"
}

private const val EMULATOR = "emulator"

internal val PortManifest.isEmulator: Boolean get() = category == EMULATOR

private fun platformOf(manifest: PortManifest): String? {
    val platform = manifest.data?.sources?.firstOrNull()?.platform ?: return null
    return if (platform == SourcePlatform.PC_STEAM || platform == SourcePlatform.PC_OTHER) PortTab.PC else platform
}

/** The console of a port is the platform of its first source; a port that reads nothing has none, and an emulator is listed with the emulators only. */
internal fun consoleOf(manifest: PortManifest): String? = if (manifest.isEmulator) null else platformOf(manifest)

/** Nothing to bring: no source the port cannot do without, and no choice to make between sources. */
internal val PortManifest.needsNothing: Boolean get() = data == null || (data?.anyOf.orEmpty().isEmpty() && data?.sources.orEmpty().none { it.required })

/** The consoles there are, the one with the most ports first: its emulators count for its place, though they are listed with the emulators only. */
internal fun consolesOf(items: List<StoreItem>): List<String> {
    val ported = items.mapNotNull { platformOf(it.entry.manifest) }.groupingBy { it }.eachCount()
    return items.mapNotNull { consoleOf(it.entry.manifest) }.distinct()
        .sortedWith(compareByDescending<String> { ported[it] ?: 0 }.thenBy { SourcePlatform.ids.indexOf(it) })
}

/** The covers of [tab] among [ui]'s shown ones. */
internal fun PortsUi.itemsOf(tab: String): List<StoreItem> = when (tab) {
    PortTab.ALL -> shown
    PortTab.INSTALLED -> installedItems()
    PortTab.STEAM -> shown.filter { it.key in owned }
    PortTab.FREE -> shown.filter { it.entry.manifest.needsNothing }
    PortTab.EMULATORS -> shown.filter { it.entry.manifest.isEmulator }
    else -> shown.filter { consoleOf(it.entry.manifest) == tab }
}

/** Whether this cover carries the "installed" mark: a game of a port is here when it can be played, the port itself when it is installed. */
internal fun PortsUi.isHere(item: StoreItem): Boolean = if (item.game != null) item.key in ready else item.entry.manifest.id in installed

/** The covers that are here; an installed port none of whose games is ready yet keeps its first cover, so that it is never missing. */
private fun PortsUi.installedItems(): List<StoreItem> = shown.filter { it.entry.manifest.id in installed }
    .groupBy { it.entry.manifest.id }
    .flatMap { (_, covers) -> covers.filter { isHere(it) }.ifEmpty { covers.take(1) } }

/** The tab [step] places from [current], stopping at both ends. */
internal fun steppedTab(tabs: List<String>, current: String, step: Int): String = tabs[(tabs.indexOf(current).coerceAtLeast(0) + step).coerceIn(0, tabs.lastIndex)]
