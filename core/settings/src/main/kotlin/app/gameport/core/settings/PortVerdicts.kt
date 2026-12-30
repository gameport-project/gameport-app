package app.gameport.core.settings

import android.content.Context
import app.gameport.core.model.PortVoteBook
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the player said about each community port, kept on this device, apart from what they said about the games. The consent to share it and the random number that tells two players
 * apart are those of [GameVerdicts].
 */
@Singleton
class PortVerdicts @Inject constructor(@ApplicationContext context: Context, private val verdicts: GameVerdicts) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _book = MutableStateFlow(PortVoteBook.fromJson(prefs.getString(BOOK, null)))

    val book: StateFlow<PortVoteBook> = _book.asStateFlow()

    val share: StateFlow<Boolean> get() = verdicts.share

    val voterId: String get() = verdicts.voterId

    fun answer(port: String, works: Boolean, version: String?) = update { it.answered(port, works, version, send = share.value) }

    @Synchronized
    fun update(change: (PortVoteBook) -> PortVoteBook) {
        val updated = change(_book.value)
        if (updated == _book.value) return
        prefs.edit().putString(BOOK, updated.toJson()).apply()
        _book.value = updated
    }

    private companion object {
        const val PREFS = "gameport_port_votes"
        const val BOOK = "book"
    }
}
