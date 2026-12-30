package app.gameport.feature.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.gameport.core.model.GameSettings
import app.gameport.core.settings.GameSettingsStore
import app.gameport.core.steam.SteamLibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the player asks of the device's graphics for one game: the size of the image, the frame rate, and how much the processor and the graphics chip may work. */
@HiltViewModel
class GamePerformanceViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: SteamLibraryRepository,
    private val settings: GameSettingsStore,
    private val installer: app.gameport.core.install.GameInstallRepository,
    device: app.gameport.core.device.DeviceProfile,
    private val reports: app.gameport.core.sync.ReportStore,
    gameDefaults: app.gameport.core.settings.GameDefaults,
) : ViewModel() {
    private val platform = app.gameport.core.model.vr.VrPlatforms.byId(device.vrPlatform?.id)

    private val appId = savedStateHandle.toRoute<GamePerformanceRoute>().appId

    val gameName: StateFlow<String> = library.observeGame(appId)
        .map { it?.name.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val gameSettings: StateFlow<GameSettings> = settings.observe(appId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), settings.get(appId))

    /** What the device says about the image it shows, read once: the screen's side for one eye and the side the system recommends. */
    val eyeSides = settings.eyeSides(platform)

    /** Something else sets the graphics of this game (an app that knows it by its package name and is running, or system properties): it takes over, and the choices of this page would not be applied. */
    val optimizerState = settings.optimizerState(platform, installer.installedPackage(appId))

    /** The frame rates this device offers, the game's own (0) first. */
    val displayRates = settings.displayRates()

    /** The game's own (0), then the round rates the screen exposes, whatever the device: the platform's own list stands in only when the screen says nothing. */
    val refreshRates: List<Int> = run {
        // Once a game's run told which rates the runtime accepts, only those among the screen's are offered; the one already chosen stays so the box can show it.
        // What the runtime accepts, as a run of a game told (on a Quest only a game that says which Quests it is made for tells it: see ReportStore.saveGameData).
        val accepted = reports.acceptedRates()
        val exposed = if (platform?.ratesFollowDisplaySetting == true) platform.refreshRates else if (accepted.isEmpty()) displayRates.rates else displayRates.rates.filter { it in accepted }.ifEmpty { accepted }
        val chosen = settings.get(appId).refreshRate
        (listOf(0) + app.gameport.core.model.PerformanceTuning.offeredRates(exposed, platform?.refreshRates.orEmpty())).let { if (chosen != 0 && chosen !in it) (it + chosen).sorted() else it }
    }

    /** What came of the rate chosen for this game in its last run (refused by the device, set by the game itself, not kept), or null when nothing is to be said. */
    val refreshOutcome: StateFlow<app.gameport.core.model.RefreshOutcome?> = gameSettings.map { current ->
        installer.installedPackage(appId)?.let(reports::refreshOutcome)?.takeIf { it.asked == current.refreshRate && it.verdict != app.gameport.core.model.RefreshOutcome.Verdict.KEPT }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /**
     * A frame rate is chosen on a Meta headset and the installed game does not declare the Quests it is made for: the runtime would refuse the rate, so the game has to be
     * patched again (the patch adds the declaration when a rate is chosen).
     */
    val refreshNeedsPatch: StateFlow<Boolean> = combine(gameSettings, installer.observeAll()) { current, _ ->
        platform?.id == app.gameport.core.model.vr.MetaQuestPlatform.id && current.refreshRate != 0 &&
            installer.installedPackage(appId) != null && !installer.declaresSupportedDevices(appId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** What the last run of this game measured, shown at the top of the page. */
    internal val lastRun: StateFlow<LastRun?> = lastRunFlow(appId, reports, settings, installer, device.countedModel, platform)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun onPatchAgain() = installer.repatch(appId)

    /** The driver proposed for this device; only a proposal. */
    val suggestedDriver = app.gameport.core.model.GpuDrivers.suggested(platform?.id, device.countedModel, device.product)

    private val drivers = app.gameport.core.model.GpuDrivers
    private val driverRules = gameDefaults.lists.map { it.gpuDrivers[appId].orEmpty() }.also { gameDefaults.start() }

    /** What Automatic gives this game now, null for the device's own driver: named beside the choice. */
    val automaticDriver: StateFlow<app.gameport.core.model.GpuDriver?> = combine(gameSettings, driverRules) { current, rules ->
        drivers.automatic(rules, platform?.id, device.countedModel, device.product, current.gpuDriverFailed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** What can be said of the driver in use from facts: the game must be patched again to load it, or its last run did without it. */
    val driverDoubt: StateFlow<DriverDoubt?> = combine(gameSettings, driverRules, installer.observeAll()) { current, rules, _ ->
        val packageName = installer.installedPackage(appId)
        val driver = drivers.resolve(current.gpuDriver, current.gpuDriverFailed, rules, platform?.id, device.countedModel, device.product)
        when {
            driver == null || packageName == null -> null
            installer.patchStateOf(appId)?.second == false -> DriverDoubt.NEEDS_PATCH
            reports.choicesOfRun(packageName)?.let { it.gpuAsked == driver.id && it.gpuChosenUsed == false && !it.gpuReverted } == true -> DriverDoubt.NOT_USED
            else -> null
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun onFrameGenerationChosen(off: Boolean) {
        settings.set(appId, gameSettings.value.copy(noFrameGeneration = off))
    }

    fun onFoveationChosen(level: Int) {
        settings.set(appId, gameSettings.value.copy(foveation = level))
    }

    fun onGpuDriverChosen(id: String) {
        // Picking what is already there, after a way back, takes the message away.
        if (id == gameSettings.value.gpuDriver) settings.clearGpuDriverFailure(appId) else settings.set(appId, gameSettings.value.copy(gpuDriver = id))
    }

    init {
        // The page can be the first to see a game after the update: the choice is put right here too, by what the game really drew with the version before.
        val packageName = installer.installedPackage(appId)
        val current = settings.get(appId).resolutionPercent
        if (packageName != null && settings.resolutionChosenBeforeFix(appId)) {
            app.gameport.core.model.PerformanceTuning.carriedOver(current, eyeSides.screen, reports.runs.value[packageName])?.let { settings.carryResolutionOver(appId, current, it) }
        }
    }

    private val noticeShown = kotlinx.coroutines.flow.MutableStateFlow(settings.resolutionChosenBeforeFix(appId))

    /** The size was chosen with an earlier version: a card says once what it means now. */
    val resolutionNotice: StateFlow<Boolean> = noticeShown

    /** The choice this game had before it was put right by what it really drew, with the size that choice asked for and the size the game drew; null when it was not changed. */
    val resolutionCarried: ResolutionCarried? = settings.resolutionCarriedFrom(appId)?.let { from ->
        val screen = eyeSides.screen
        val drawn = installer.installedPackage(appId)?.let { reports.runs.value[it] }?.shownImage
        if (screen == null || drawn == null) null else ResolutionCarried(from, app.gameport.core.model.PerformanceTuning.scaledSizes(screen.first, screen.second, from), drawn, settings.get(appId).resolutionPercent,
            app.gameport.core.model.PerformanceTuning.scaledSizes(screen.first, screen.second, settings.get(appId).resolutionPercent))
    }

    fun onResolutionNoticeSeen() {
        settings.resolutionNoticeSeen(appId)
        noticeShown.value = false
    }

    /** The defaults of GamePort's settings: what a game that made no choice of its own gets. */
    val defaults: StateFlow<app.gameport.core.model.PlayerDefaults> = settings.defaults

    /** GamePort cannot sharpen this game at all on this device. */
    val sharpeningUnavailable: StateFlow<Boolean> = settings.observeSharpeningUnavailable(appId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** GamePort's sharpening stopped itself in this game because it slowed it. */
    val sharpeningStopped: StateFlow<Boolean> = settings.observeSharpeningStopped(appId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** The family of this device, which says how the sharpening is done and the levels offered. */
    val platformId: String? get() = platform?.id

    fun onSharpeningForced(forced: Boolean) = settings.set(appId, gameSettings.value.copy(sharpeningForced = forced))

    fun onSharpeningChosen(level: app.gameport.core.model.Sharpness?) = settings.set(appId, gameSettings.value.copy(sharpening = level))

    fun onSharpenArea(percent: Int?) = settings.set(appId, gameSettings.value.copy(sharpenArea = percent))

    fun onResolutionChosen(percent: Int) = settings.set(appId, gameSettings.value.copy(resolutionPercent = percent))
    /** The rate, and with it the image size when the rate only comes with a smaller picture (one change, so the second does not overwrite the first). */
    fun onRefreshRateChosen(rate: Int, resolutionPercent: Int? = null) =
        settings.set(appId, gameSettings.value.copy(refreshRate = rate, resolutionPercent = resolutionPercent ?: gameSettings.value.resolutionPercent))
    fun onCpuLevelChosen(level: Int) = settings.set(appId, gameSettings.value.copy(cpuLevel = level))
    fun onGpuLevelChosen(level: Int) = settings.set(appId, gameSettings.value.copy(gpuLevel = level))

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Why the chosen graphics driver may not be the one the game runs with. */
enum class DriverDoubt { NEEDS_PATCH, NOT_USED }

/** A choice put right by what the game really drew: the percentage it was and the size it asked for, the size the game drew, and the percentage and size it is now. */
data class ResolutionCarried(val fromPercent: Int, val asked: Pair<Int, Int>, val drawn: Pair<Int, Int>, val toPercent: Int, val now: Pair<Int, Int>)
