package app.gameport.feature.ports

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.SourcePlatform

/** The name of a platform the files of a port come from, as the player reads it: its id when it is one this version does not know. */
@Composable
internal fun platformName(id: String): String = platformText(id)?.let { stringResource(it) } ?: id.replace('-', ' ').uppercase()

/** The same where the line has to say it is a computer game: "PC (Steam)". */
@Composable
internal fun platformLongName(id: String): String = if (id == SourcePlatform.PC_STEAM) stringResource(R.string.platform_pc_steam_long) else platformName(id)

@StringRes
internal fun platformText(id: String): Int? = when (id) {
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
    SourcePlatform.N3DS -> R.string.platform_3ds
    SourcePlatform.GBA -> R.string.platform_gba
    SourcePlatform.PS1 -> R.string.platform_ps1
    SourcePlatform.PS2 -> R.string.platform_ps2
    SourcePlatform.XBOX -> R.string.platform_xbox
    SourcePlatform.XBOX_360 -> R.string.platform_xbox360
    SourcePlatform.DREAMCAST -> R.string.platform_dreamcast
    SourcePlatform.ARCADE -> R.string.platform_arcade
    else -> null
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
