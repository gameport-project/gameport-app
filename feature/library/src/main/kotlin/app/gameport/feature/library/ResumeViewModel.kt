package app.gameport.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gameport.core.device.DeviceProfile
import app.gameport.core.model.PortReports
import app.gameport.core.sync.PortReportsCache
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import app.gameport.core.settings.PlaytimeStore
import app.gameport.core.steam.AchievementsRepository
import app.gameport.core.sync.SaveStateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

/** What the card of the game to resume tells about it: the time played here, when its saves were last in step with Steam, and its achievements. */
data class ResumeInfo(val playedMinutes: Int = 0, val savedAt: Long? = null, val unlocked: Int = 0, val achievements: Int = 0)

@HiltViewModel
class ResumeViewModel @Inject constructor(
    private val playtime: PlaytimeStore,
    private val saves: SaveStateRepository,
    private val achievementsRepository: AchievementsRepository,
    private val reportsCache: PortReportsCache,
    device: DeviceProfile,
) : ViewModel() {
    val deviceKind: String = device.kind

    /** What players said of the ports whose card was highlighted. */
    val portReports: StateFlow<Map<String, PortReports>> = reportsCache.known

    fun loadPortReports(port: String) {
        viewModelScope.launch { runCatching { reportsCache.load(port) } }
    }

    fun observe(appId: Int): Flow<ResumeInfo> = combine(
        playtime.observe(appId),
        saves.observe(appId),
        // What was kept from the last reading: the home asks Steam nothing for this.
        flow { emit(achievementsRepository.kept(appId)) },
    ) { millis, overview, kept ->
        ResumeInfo(
            playedMinutes = (millis / 60_000L).toInt(),
            savedAt = overview.cloudSeenMillis.takeIf { overview.files.isNotEmpty() && overview.inSync && it > 0 },
            unlocked = kept?.unlockedCount ?: 0,
            achievements = kept?.items?.size ?: 0,
        )
    }
}
