package app.gameport.feature.ports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.device.DeviceProfile
import app.gameport.core.model.PortReports
import app.gameport.core.sync.PortReportsCache
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What players said of the ports whose card was highlighted. */
@HiltViewModel
class PortReportsViewModel @Inject constructor(private val cache: PortReportsCache, device: DeviceProfile) : ViewModel() {
    val deviceKind: String = device.kind

    val known: StateFlow<Map<String, PortReports>> = cache.known

    fun load(port: String) {
        viewModelScope.launch { runCatching { cache.load(port) } }
    }
}
