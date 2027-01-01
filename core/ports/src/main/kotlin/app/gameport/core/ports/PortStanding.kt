package app.gameport.core.ports

import app.gameport.core.catalog.PortManifest
import app.gameport.core.catalog.SourcePlatform
import app.gameport.core.catalog.neededSteam

/** Where a port stands for the player, as its card says it. */
enum class PortStanding { READY, UPDATE, FILES_MISSING, NEEDS_STEAM, NEEDS_FILES, NOTHING_TO_PROVIDE }

/** The standing of a cover: the port itself, or one of its games when it plays several ([game]). */
fun portStanding(manifest: PortManifest, game: String?, installed: Boolean, ready: Boolean, hasUpdate: Boolean): PortStanding = when {
    installed && ready -> if (hasUpdate) PortStanding.UPDATE else PortStanding.READY
    installed -> PortStanding.FILES_MISSING
    manifest.neededSteam(game).isNotEmpty() -> PortStanding.NEEDS_STEAM
    manifest.data?.sources.orEmpty().any { it.required && it.type != "steam" } -> PortStanding.NEEDS_FILES
    else -> PortStanding.NOTHING_TO_PROVIDE
}

/** The console the files of a port come from, "pc" for any computer; null for a port that reads none. */
fun PortManifest.cardPlatform(): String? =
    data?.sources?.firstOrNull()?.platform?.let { if (it == SourcePlatform.PC_STEAM || it == SourcePlatform.PC_OTHER) "pc" else it }

/** Brings what is newer: the app of the port, and the files of the games Steam has a newer build of. */
fun PortInstaller.bringNewer(manifest: PortManifest, platformId: String?, newer: PortUpdate) =
    install(manifest, platformId, newer.games, filesOnly = !newer.app, refresh = true)
