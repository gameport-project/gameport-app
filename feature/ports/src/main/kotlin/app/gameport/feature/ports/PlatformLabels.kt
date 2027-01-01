package app.gameport.feature.ports

import androidx.annotation.StringRes

@StringRes
internal fun categoryName(id: String): Int = when (id) {
    "source-port" -> R.string.category_source_port
    "decomp" -> R.string.category_decomp
    "engine" -> R.string.category_engine
    "emulator" -> R.string.category_emulator
    "wrapper" -> R.string.category_wrapper
    else -> R.string.category_vr_mod
}
