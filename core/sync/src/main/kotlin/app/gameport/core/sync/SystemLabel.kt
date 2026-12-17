package app.gameport.core.sync

import android.os.Build
import app.gameport.core.device.DeviceProfile

/** The version of the system as a player knows it (PICO OS 5.13.8, a Horizon OS build); the build of the system where the version cannot be told. */
internal fun systemLabelOf(device: DeviceProfile): String {
    val platform = device.vrPlatform
    val version = platform?.osVersionProperty?.let { property ->
        runCatching { ProcessBuilder("getprop", property).redirectErrorStream(true).start().inputStream.bufferedReader().use { it.readText().trim() } }.getOrNull()
    }
    return platform?.osVersionName(version, Build.DISPLAY.orEmpty()) ?: Build.VERSION.INCREMENTAL.orEmpty()
}
