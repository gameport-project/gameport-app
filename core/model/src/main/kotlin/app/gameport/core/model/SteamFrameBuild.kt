package app.gameport.core.model

import java.util.zip.ZipFile

/**
 * One build made for both the Meta store and the Steam Frame ships Meta's OpenXR loader and Valve's side by side, and takes its path by the device's name. On a Quest it takes the store's,
 * which checks a purchase nobody made there. On every headset it is told the Frame's name, and takes the path of the copy the player owns.
 */
object SteamFrameBuild {
    private val LOADERS = listOf("lib/arm64-v8a/libopenxr_loader_meta.so", "lib/arm64-v8a/libopenxr_loader_valve.so")

    /** The workarounds that the installed package asks for by what it ships, its APKs being [apks], on a headset of [family], null on a device that is not one. */
    fun workarounds(apks: List<String>, family: String?): Set<String> {
        if (family == null) return emptySet()
        val missing = LOADERS.toMutableSet()
        for (apk in apks) runCatching { ZipFile(apk).use { zip -> missing.removeAll { zip.getEntry(it) != null } } }
        return if (missing.isEmpty()) setOf("steam_frame_identity") else emptySet()
    }
}
