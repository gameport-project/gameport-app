package app.gameport.feature.ports

import androidx.annotation.StringRes
import app.gameport.core.catalog.SourcePlatform

/** The name of a platform the files of a port come from, as the player reads it. */
@StringRes
internal fun platformName(id: String): Int = when (id) {
    SourcePlatform.PC_STEAM -> R.string.platform_pc_steam
    SourcePlatform.PC_OTHER -> R.string.platform_pc_other
    SourcePlatform.N64 -> R.string.platform_n64
    SourcePlatform.GAMECUBE -> R.string.platform_gamecube
    SourcePlatform.WII -> R.string.platform_wii
    SourcePlatform.SWITCH -> R.string.platform_switch
    SourcePlatform.PS3 -> R.string.platform_ps3
    SourcePlatform.PS4 -> R.string.platform_ps4
    SourcePlatform.PS5 -> R.string.platform_ps5
    SourcePlatform.PSP -> R.string.platform_psp
    else -> R.string.platform_3ds
}

@StringRes
internal fun categoryName(id: String): Int = when (id) {
    "source-port" -> R.string.category_source_port
    "decomp" -> R.string.category_decomp
    "engine" -> R.string.category_engine
    "emulator" -> R.string.category_emulator
    "wrapper" -> R.string.category_wrapper
    else -> R.string.category_vr_mod
}
