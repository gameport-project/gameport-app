package app.gameport.core.install

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** [KeptCopies] on disk. */
internal class KeptCopiesStore(context: Context) : KeptCopies {
    private val prefs = context.getSharedPreferences("gameport_kept_copies", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(prefs.all.mapNotNull { (key, value) -> key.toIntOrNull()?.let { it to value.toString() } }.toMap())

    val all: StateFlow<Map<Int, String>> = state.asStateFlow()

    override fun get(appId: Int): String? = state.value[appId]

    override fun keep(appId: Int, packageName: String) {
        prefs.edit().putString(appId.toString(), packageName).apply()
        state.update { it + (appId to packageName) }
    }

    override fun forget(appId: Int) {
        if (appId !in state.value) return
        prefs.edit().remove(appId.toString()).apply()
        state.update { it - appId }
    }
}
