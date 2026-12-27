package app.gameport.core.settings

import android.content.Context
import app.gameport.core.model.OfficialClientBook
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What became of the runs with Valve's own Steam client, kept on this device. The rules are in [OfficialClientBook]; this keeps it. Nothing is written for a player who never turned it on. */
@Singleton
class OfficialClientStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("gameport_official_client", Context.MODE_PRIVATE)
    private val _book = MutableStateFlow(OfficialClientBook.fromJson(prefs.getString(BOOK, null)))

    val book: StateFlow<OfficialClientBook> = _book.asStateFlow()

    @Synchronized
    fun update(change: (OfficialClientBook) -> OfficialClientBook) {
        val updated = change(_book.value)
        if (updated == _book.value) return
        prefs.edit().putString(BOOK, updated.toJson()).apply()
        _book.value = updated
    }

    private companion object {
        const val BOOK = "book"
    }
}
