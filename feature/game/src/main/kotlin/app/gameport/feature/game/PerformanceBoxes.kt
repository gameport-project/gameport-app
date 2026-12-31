package app.gameport.feature.game

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Deblur
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AccentSlider
import app.gameport.core.designsystem.component.ChoiceCard
import app.gameport.core.designsystem.component.NoticeBlock
import app.gameport.core.designsystem.component.NoticeLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.PerformanceTeal
import app.gameport.core.designsystem.theme.PerformanceViolet
import app.gameport.core.designsystem.theme.SharpnessPink
import app.gameport.core.settings.OptimizerState

/** The Vulkan driver the game is started with: Automatic (with the driver it gives), the device's own, or one of the few GamePort carries. */
@Composable
internal fun DriverChoice(chosen: String, failed: String, automatic: app.gameport.core.model.GpuDriver?, suggested: app.gameport.core.model.GpuDriver?, doubt: DriverDoubt?, onChosen: (String) -> Unit, onPatchAgain: () -> Unit) {
    val drivers = app.gameport.core.model.GpuDrivers
    val ids = listOf(drivers.AUTOMATIC, drivers.DEVICE) + drivers.ALL.map { it.id }
    val warning = when {
        failed.isNotEmpty() -> stringResource(R.string.gameperf_driver_failed, drivers.byId(failed)?.name ?: failed)
        doubt == DriverDoubt.NOT_USED -> stringResource(R.string.gameperf_driver_not_used)
        doubt == DriverDoubt.NEEDS_PATCH -> stringResource(R.string.gameperf_driver_patch)
        else -> null
    }
    ChoiceCard(
        title = stringResource(R.string.gameperf_driver),
        text = stringResource(R.string.gameperf_driver_legend) + (suggested?.let { "\n" + stringResource(R.string.gameperf_driver_suggested, it.name) } ?: ""),
        labels = listOf(
            stringResource(R.string.gameperf_driver_automatic, automatic?.name ?: stringResource(R.string.gameperf_driver_device)),
            stringResource(R.string.gameperf_driver_device),
        ) + drivers.ALL.map { it.name },
        selected = ids.indexOf(chosen).coerceAtLeast(0),
        onSelect = { onChosen(ids[it]) },
        warning = warning,
        accent = CompatOrange,
        dropdown = true,
        icon = Icons.Filled.DeveloperBoard,
        tint = PerformanceViolet,
        extra = if (doubt != DriverDoubt.NEEDS_PATCH) null else { {
            PillButton(stringResource(R.string.gameperf_refresh_patch_action), Icons.Filled.Build, onPatchAgain)
        } },
    )
}

/** The foveation of the game: its own, or one in its place. [free]: the driver in use has its foveation drawn by GamePort, which follows any strength; the device's own has four levels. */
@Composable
internal fun FoveationBox(level: Int, free: Boolean, onChosen: (Int) -> Unit) {
    // Free: -5 and below is the game's own, then 0 (off) to 100. Levels: -1 the game's own, 0 to 3.
    val start = if (free) when { level < 0 -> -5f; level in 1..3 -> level * 33f; else -> level.toFloat() } else when { level <= 3 -> level.toFloat(); level < 40 -> 1f; level < 70 -> 2f; else -> 3f }
    var moving by androidx.compose.runtime.remember(level, free) { androidx.compose.runtime.mutableStateOf(start) }
    fun value(at: Float): Int = if (!free) at.toInt() else if (at < -2) -1 else if (at < 10) 0 else at.toInt()
    val names = listOf(R.string.gameperf_foveation_game, R.string.gameperf_foveation_off, R.string.gameperf_foveation_low, R.string.gameperf_foveation_medium, R.string.gameperf_foveation_high)
    val shown = value(moving)
    SettingCard(
        stringResource(R.string.gameperf_foveation),
        text = stringResource(R.string.gameperf_foveation_legend),
        icon = Icons.Filled.CenterFocusStrong,
        tint = PerformanceViolet,
        controlWidth = 72.dp,
        control = { Text(if (free && shown > 0) "$shown %" else stringResource(names[shown.coerceIn(-1, 3) + 1]), style = MaterialTheme.typography.titleMedium) },
    ) {
        AccentSlider(
            value = moving,
            onValueChange = { moving = it },
            onValueChangeFinished = { onChosen(value(moving)) },
            valueRange = if (free) -5f..100f else -1f..3f,
            steps = if (free) 0 else 3,
            color = PerformanceViolet,
        )
    }
}

/** The frame rate chosen did not apply in the last run: the device refused it, the game sets its own, or the frames came at another rate. Doubts are told in orange under the option. */
@Composable
internal fun RefreshOutcomeNotice(outcome: app.gameport.core.model.RefreshOutcome) {
    val text = when (outcome.verdict) {
        app.gameport.core.model.RefreshOutcome.Verdict.REFUSED -> stringResource(R.string.gameperf_refresh_refused, outcome.asked)
        app.gameport.core.model.RefreshOutcome.Verdict.GAME_OWN -> stringResource(R.string.gameperf_refresh_game_own, outcome.gameAsked)
        app.gameport.core.model.RefreshOutcome.Verdict.NOT_KEPT -> stringResource(R.string.gameperf_refresh_not_kept, outcome.asked, outcome.observed)
        else -> return
    }
    NoticeBlock(listOf(NoticeLine(text, textColor = CompatOrange)))
}

/** Something else sets the graphics of this game: it takes over, and nothing here would be applied. */
@Composable
internal fun OptimizerNotice(state: OptimizerState) {
    NoticeBlock(listOf(NoticeLine(stringResource(if (state == OptimizerState.APP) R.string.gameperf_optimizer else R.string.gameperf_optimizer_properties), textColor = CompatOrange)))
}

/** A frame rate is chosen on a Quest and the game has to be patched again for the runtime to offer it: the reason, and the button that does it. */
@Composable
internal fun PatchAgainRow(onPatchAgain: () -> Unit) {
    val patch: @Composable () -> Unit = { PillButton(stringResource(R.string.gameperf_refresh_patch_action), Icons.Filled.Build, onPatchAgain) }
    NoticeBlock(listOf(NoticeLine(stringResource(R.string.gameperf_refresh_patch), actions = lineActions(ownLine = true, patch), textColor = CompatOrange)))
}

/** Said once for a size chosen with an earlier version: what the size means now, and the button that closes the card. */
@Composable
internal fun ResolutionChangedNotice(carried: ResolutionCarried?, onSeen: () -> Unit) {
    val text = if (carried == null) stringResource(R.string.gameperf_resolution_changed)
    else stringResource(R.string.gameperf_resolution_carried, carried.drawn.first, carried.drawn.second, carried.fromPercent, carried.asked.first, carried.asked.second, carried.toPercent, carried.now.first, carried.now.second)
    val seen: @Composable () -> Unit = { PillButton(stringResource(R.string.gameperf_resolution_changed_ok), Icons.Filled.Check, onSeen) }
    NoticeBlock(listOf(NoticeLine(text, dot = MaterialTheme.colorScheme.onSurfaceVariant, actions = lineActions(ownLine = true, seen))))
}

/** The sharpening of a game among the levels this device offers. Picking the level of GamePort's settings keeps the game following them. */
@Composable
internal fun SharpnessChoice(
    chosen: app.gameport.core.model.Sharpness?,
    default: app.gameport.core.model.Sharpness,
    platformId: String?,
    onChosen: (app.gameport.core.model.Sharpness?) -> Unit,
    extra: (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit)? = null,
) {
    val sharpening = app.gameport.core.model.Sharpening
    val own = sharpening.byGamePort(platformId)
    val levels = sharpening.offered(platformId)
    val names = levels.associateWith { stringResource(sharpnessName(it, own)) }
    val general = sharpening.shown(default, platformId)
    ChoiceCard(
        title = stringResource(R.string.gameperf_sharpening),
        text = stringResource(if (own) R.string.gameperf_sharpening_legend_centre else R.string.gameperf_sharpening_legend),
        labels = levels.map { names.getValue(it) },
        selected = levels.indexOf(chosen?.let { sharpening.shown(it, platformId) } ?: general),
        onSelect = { onChosen(levels[it].takeIf { level -> level != general }) },
        extra = extra,
        // The levels stand next to the name: the card stays short.
        inline = true,
        accent = PerformanceTeal,
        icon = Icons.Filled.Deblur,
        tint = SharpnessPink,
    )
}

private fun sharpnessName(level: app.gameport.core.model.Sharpness, own: Boolean): Int = when (level) {
    app.gameport.core.model.Sharpness.OFF -> R.string.gameperf_filter_off
    app.gameport.core.model.Sharpness.LOW -> R.string.gameperf_sharpness_low
    app.gameport.core.model.Sharpness.MEDIUM -> if (own) R.string.gameperf_sharpness_medium else R.string.gameperf_filter_on
    app.gameport.core.model.Sharpness.HIGH -> R.string.gameperf_sharpness_high
}
