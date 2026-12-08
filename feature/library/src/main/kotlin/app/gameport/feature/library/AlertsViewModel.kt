package app.gameport.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.model.AlertDisplay
import app.gameport.core.settings.AndroidAlertStore
import app.gameport.core.sync.AndroidAlertChecker
import app.gameport.core.sync.AndroidCatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One game of the bell: its name (the catalog's), why it is told, and whether the player has looked at it. */
data class AlertItem(val appId: Int, val name: String, val wishlist: Boolean, val library: Boolean, val unread: Boolean)

/** What the bell and the card of the home show. */
data class AlertsUi(val display: AlertDisplay = AlertDisplay.BELL, val items: List<AlertItem> = emptyList(), val folded: Boolean = false) {
    val unread: Int get() = items.count { it.unread }
}

/** The bell next to the Discord button: the games of the library and the wishlist that got an Android version, looked for when the home opens. */
@HiltViewModel
class AlertsViewModel @Inject constructor(
    private val store: AndroidAlertStore,
    private val checker: AndroidAlertChecker,
    private val catalog: AndroidCatalogRepository,
) : ViewModel() {
    val ui: StateFlow<AlertsUi> = combine(store.book, store.display, store.folded, catalog.observe()) { book, display, folded, android ->
        val names = android?.apps?.associate { it.appid to it.name }.orEmpty()
        // Newest first; a game the catalog no longer names has nothing to show.
        val items = book.alerts.asReversed().mapNotNull { alert ->
            names[alert.appId]?.let { AlertItem(alert.appId, it, alert.wishlist, alert.library, !alert.read) }
        }
        AlertsUi(display, items, folded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertsUi(store.display.value, emptyList(), store.folded.value))

    init {
        // Looked for when the home is first made (the app starts), and again when the setting leaves "off".
        viewModelScope.launch {
            store.display.map { it != AlertDisplay.OFF }.distinctUntilChanged().filter { it }.collect {
                try {
                    checker.check()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Nothing to tell: the next start looks again.
                }
            }
        }
    }

    fun onRead(appId: Int) = store.update { it.read(appId) }

    fun onReadAll() = store.update { it.readAll() }

    fun onFold(folded: Boolean) = store.setFolded(folded)
}
