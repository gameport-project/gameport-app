package app.gameport.feature.game

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ChoiceCard
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.component.PercentSlider
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.layout.PageColumn
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.PerformanceGreen
import app.gameport.core.designsystem.theme.PerformanceTeal
import app.gameport.core.designsystem.theme.PerformanceViolet
import app.gameport.core.designsystem.theme.SharpnessPink
import app.gameport.core.model.GameSettings
import app.gameport.core.model.PerformanceTuning
import app.gameport.core.settings.DisplayRates
import app.gameport.core.settings.EyeSides
import app.gameport.core.settings.OptimizerState

@Composable
fun GamePerformanceScreen(onBack: () -> Unit, viewModel: GamePerformanceViewModel = hiltViewModel()) {
    val settings by viewModel.gameSettings.collectAsStateWithLifecycle()
    val gameName by viewModel.gameName.collectAsStateWithLifecycle()
    val refreshNeedsPatch by viewModel.refreshNeedsPatch.collectAsStateWithLifecycle()
    val refreshOutcome by viewModel.refreshOutcome.collectAsStateWithLifecycle()
    val lastRun by viewModel.lastRun.collectAsStateWithLifecycle()
    val resolutionNotice by viewModel.resolutionNotice.collectAsStateWithLifecycle()
    val defaults by viewModel.defaults.collectAsStateWithLifecycle()
    val sharpeningStopped by viewModel.sharpeningStopped.collectAsStateWithLifecycle()
    val sharpeningUnavailable by viewModel.sharpeningUnavailable.collectAsStateWithLifecycle()
    val driverDoubt by viewModel.driverDoubt.collectAsStateWithLifecycle()
    GamePerformanceContent(
        settings, gameName, viewModel.eyeSides, viewModel.optimizerState, viewModel.refreshRates, viewModel.displayRates, refreshNeedsPatch, viewModel::onPatchAgain, onBack,
        viewModel::onResolutionChosen, viewModel::onRefreshRateChosen, viewModel::onCpuLevelChosen, viewModel::onGpuLevelChosen, refreshOutcome, lastRun,
                resolutionNotice = resolutionNotice, resolutionCarried = viewModel.resolutionCarried, onResolutionNoticeSeen = viewModel::onResolutionNoticeSeen,
        defaults = defaults, platformId = viewModel.platformId, sharpeningStopped = sharpeningStopped, sharpeningUnavailable = sharpeningUnavailable, onSharpeningForced = viewModel::onSharpeningForced, onSharpenArea = viewModel::onSharpenArea, onSharpeningChosen = viewModel::onSharpeningChosen,
        suggestedDriver = viewModel.suggestedDriver, automaticDriver = viewModel.automaticDriver.collectAsStateWithLifecycle().value, driverDoubt = driverDoubt, onDriverChosen = viewModel::onGpuDriverChosen, onFoveationChosen = viewModel::onFoveationChosen, onFrameGenerationChosen = viewModel::onFrameGenerationChosen,
    )
}

@Composable
internal fun GamePerformanceContent(
    settings: GameSettings,
    gameName: String,
    eyeSides: EyeSides,
    optimizerState: OptimizerState,
    refreshRates: List<Int>,
    displayRates: DisplayRates,
    refreshNeedsPatch: Boolean,
    onPatchAgain: () -> Unit,
    onBack: () -> Unit,
    onResolutionChosen: (Int) -> Unit,
    onRefreshRateChosen: (Int, Int?) -> Unit,
    onCpuLevelChosen: (Int) -> Unit,
    onGpuLevelChosen: (Int) -> Unit,
    refreshOutcome: app.gameport.core.model.RefreshOutcome? = null,
    lastRun: LastRun? = null,
    resolutionNotice: Boolean = false,
    resolutionCarried: ResolutionCarried? = null,
    onResolutionNoticeSeen: () -> Unit = {},
    defaults: app.gameport.core.model.PlayerDefaults = app.gameport.core.model.PlayerDefaults(),
    platformId: String? = null,
    sharpeningStopped: Boolean = false,
    sharpeningUnavailable: Boolean = false,
    onSharpeningForced: (Boolean) -> Unit = {},
    onSharpenArea: (Int?) -> Unit = {},
    onSharpeningChosen: (app.gameport.core.model.Sharpness?) -> Unit = {},
    suggestedDriver: app.gameport.core.model.GpuDriver? = null,
    driverDoubt: DriverDoubt? = null,
    automaticDriver: app.gameport.core.model.GpuDriver? = null,
    onDriverChosen: (String) -> Unit = {},
    onFoveationChosen: (Int) -> Unit = {},
    onFrameGenerationChosen: (Boolean) -> Unit = {},
) {
    val performance = PerformanceTuning
    var pendingRate by remember { mutableStateOf<Int?>(null) }
    pendingRate?.let { rate ->
        val at = displayRates.lowerResolutionAt(rate)
        val best = displayRates.best
        if (at != null && best != null) {
            // The image size held to what the mode shows: lowered now when it is above, and the slider then stops there.
            val cap = PerformanceTuning.capForMode(at, eyeSides.screen)
            val now = currentPercent(settings.resolutionPercent, eyeSides, lastRun?.stats?.ownImage)
            val lowered = cap?.takeIf { now > it }
            ConfirmDialog(
                title = stringResource(R.string.gameperf_refresh_lower_title, rate),
                text = if (lowered != null) stringResource(R.string.gameperf_refresh_lower_text_cap, rate, at.first, at.second, best.first, best.second, lowered)
                else stringResource(R.string.gameperf_refresh_lower_text, rate, at.first, at.second, best.first, best.second),
                confirmLabel = stringResource(R.string.gameperf_refresh_lower_confirm, rate),
                confirmIcon = Icons.Filled.Check,
                dismissLabel = stringResource(R.string.gameperf_refresh_lower_cancel),
                dismissIcon = Icons.Filled.Close,
                onConfirm = { onRefreshRateChosen(rate, lowered); pendingRate = null },
                onDismiss = { pendingRate = null },
            )
        }
    }
    val levelLabels = listOf(R.string.gamecompat_mode_auto, R.string.gameperf_level_saving, R.string.gameperf_level_low, R.string.gameperf_level_high, R.string.gameperf_level_boost).map { stringResource(it) }
    SubPage(stringResource(R.string.gameperf_title), gameName, onBack, mark = { MarkTile(Icons.Filled.Speed, tint = KindBlue) }) {
        PageColumn(gap = 8.dp) {
                // What the last run of the game made of these choices comes first.
                lastRun?.let { LastRunPerformanceRow(it, Modifier.fillMaxWidth()) }
                if (optimizerState != OptimizerState.NONE) {
                    // Something else sets the graphics of this game: its choices are the ones that count, and these would only be a second setting.
                    OptimizerNotice(optimizerState)
                } else {
                    // At a rate that only comes with a smaller picture, the slider stops at the largest image that picture can show.
                    val resolutionCap = settings.refreshRate.takeIf { it != 0 }?.let { displayRates.lowerResolutionAt(it) }?.let { PerformanceTuning.capForMode(it, eyeSides.screen) }
                    if (resolutionNotice && settings.resolutionPercent != PerformanceTuning.DEFAULT_RESOLUTION) ResolutionChangedNotice(resolutionCarried, onResolutionNoticeSeen)
                    ResolutionBox(settings.resolutionPercent, eyeSides, onResolutionChosen, resolutionCap, settings.refreshRate, lastRun)
                    Spacer(Modifier) // The picture size stands a little apart from the rest.
                    ChoiceCard(
                        title = stringResource(R.string.gameperf_refresh),
                        text = stringResource(R.string.gameperf_refresh_legend),
                        labels = refreshRates.map { if (it == 0) stringResource(R.string.gameperf_refresh_game) else "$it Hz" },
                        selected = refreshRates.indexOf(settings.refreshRate).coerceAtLeast(0),
                        onSelect = {
                            // A rate that only comes with a smaller picture than the screen's own is confirmed first.
                            val rate = refreshRates[it]
                            if (rate != 0 && displayRates.lowerResolutionAt(rate) != null) pendingRate = rate else onRefreshRateChosen(rate, null)
                        },
                        accent = PerformanceTeal,
                        icon = Icons.Filled.Speed,
                        tint = PerformanceGreen,
                    )
                    refreshOutcome?.let { RefreshOutcomeNotice(it) }
                    if (refreshNeedsPatch) PatchAgainRow(onPatchAgain)
                    ChoiceCard(
                        title = stringResource(R.string.gameperf_cpu_level),
                        text = stringResource(R.string.gameperf_cpu_level_legend),
                        labels = levelLabels,
                        selected = performance.LEVELS.indexOf(settings.cpuLevel).coerceAtLeast(0),
                        onSelect = { onCpuLevelChosen(performance.LEVELS[it]) },
                        accent = PerformanceTeal,
                        icon = Icons.Filled.Memory,
                    )
                    ChoiceCard(
                        title = stringResource(R.string.gameperf_gpu_level),
                        text = stringResource(R.string.gameperf_gpu_level_legend),
                        labels = levelLabels,
                        selected = performance.LEVELS.indexOf(settings.gpuLevel).coerceAtLeast(0),
                        onSelect = { onGpuLevelChosen(performance.LEVELS[it]) },
                        accent = PerformanceTeal,
                        icon = Icons.Filled.GraphicEq,
                    )
                }
                // The sharpening is not something an optimizer sets: it stays whatever sets the rest.
                if (app.gameport.core.model.Sharpening.offeredOn(platformId)) {
                    val asked = (settings.sharpening ?: defaults.sharpening) != app.gameport.core.model.Sharpness.OFF
                    val own = asked && app.gameport.core.model.Sharpening.byGamePort(platformId)
                    // What only GamePort's own sharpening has stays inside the card of the sharpening.
                    SharpnessChoice(settings.sharpening, defaults.sharpening, platformId, onSharpeningChosen, extra = if (!own) null else { {
                        // GamePort stops its sharpening in a game it slows down; the player may keep it all the same.
                        if (sharpeningUnavailable) {
                            Text(stringResource(R.string.gameperf_sharpening_unavailable), color = CompatOrange, style = MaterialTheme.typography.bodySmall)
                        } else {
                            PercentSlider(
                                title = stringResource(R.string.gameperf_sharpening_area),
                                percent = settings.sharpenArea ?: defaults.sharpenArea,
                                range = app.gameport.core.model.Sharpening.AREA_RANGE,
                                onChosen = { onSharpenArea(app.gameport.core.model.Sharpening.area(it).takeIf { area -> area != defaults.sharpenArea }) },
                                color = SharpnessPink,
                            )
                            SwitchRow(
                                stringResource(R.string.gameperf_sharpening_force),
                                checked = settings.sharpeningForced,
                                onCheckedChange = onSharpeningForced,
                                text = stringResource(R.string.gameperf_sharpening_force_legend),
                            )
                            if (sharpeningStopped && !settings.sharpeningForced) Text(stringResource(R.string.gameperf_sharpening_stopped), color = CompatOrange, style = MaterialTheme.typography.bodySmall)
                        }
                    } })
                }
                // The driver is not something an optimizer sets either.
                if (app.gameport.core.model.GpuDrivers.offeredOn(platformId)) {
                    DriverChoice(settings.gpuDriver, settings.gpuDriverFailed, automaticDriver, suggestedDriver, driverDoubt, onDriverChosen, onPatchAgain)
                    FoveationBox(settings.foveation, free = settings.gpuDriver.let { it != app.gameport.core.model.GpuDrivers.DEVICE && (it.isNotEmpty() || automaticDriver != null) }, onChosen = onFoveationChosen)
                    // Offered for a game seen generating frames, and as long as it is turned off.
                    if (settings.noFrameGeneration || lastRun?.stats?.usesSpaceWarp == true) ChoiceCard(
                        title = stringResource(R.string.gameperf_framegen),
                        text = stringResource(R.string.gameperf_framegen_legend),
                        labels = listOf(stringResource(R.string.gameperf_foveation_game), stringResource(R.string.gameperf_foveation_off)),
                        selected = if (settings.noFrameGeneration) 1 else 0,
                        onSelect = { onFrameGenerationChosen(it == 1) },
                        icon = Icons.Filled.Animation,
                        tint = PerformanceViolet,
                    )
                }
        }
    }
}
