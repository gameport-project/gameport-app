package app.gameport.feature.game

import android.text.format.Formatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.InfoStrip
import app.gameport.core.designsystem.component.Measure
import app.gameport.core.designsystem.component.MeasureRow
import app.gameport.core.designsystem.component.StripNote
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.stage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The share of the image bar that a resolution of 150 % of the screen fills. */
private const val FULL_RESOLUTION_PERCENT = 150f

/**
 * The facts about the game in one strip: how big it is and, for an installed one, how long it was played and its version (before the install: when it came out and how it is
 * played); then what the last run measured, or why there is nothing.
 */
@Composable
internal fun GameStrip(content: GameUiState.Content, flags: GameFlags, lastRun: LastRun?, installedVersion: String?, page: GamePageExtras) {
    val context = LocalContext.current
    val build = content.game.androidBuild
    val none = stringResource(R.string.game_info_unknown)
    val facts = buildList {
        add(stringResource(R.string.game_info_download) to (build?.downloadBytes?.let { Formatter.formatFileSize(context, it) } ?: none))
        add(stringResource(R.string.game_info_installed) to (build?.installBytes?.let { Formatter.formatFileSize(context, it) } ?: none))
        if (flags.installed) {
            add(stringResource(R.string.game_info_played_device) to durationText((content.playtime.deviceMillis / 60_000L).toInt()))
            content.playtime.steamMinutes?.let { add(stringResource(R.string.game_info_played_steam) to durationText(it)) }
            installedVersion?.let { add(stringResource(R.string.game_info_version) to it) }
        } else {
            page.release?.let { releaseDate(it) }?.let { add(stringResource(R.string.game_info_release) to it) }
            val modes = page.modes.mapNotNull {
                when (it) {
                    "single" -> stringResource(R.string.game_mode_single)
                    "multi" -> stringResource(R.string.game_mode_multi)
                    "coop" -> stringResource(R.string.game_mode_coop)
                    else -> null
                }
            }
            if (modes.isNotEmpty()) add(stringResource(R.string.game_info_play) to modes.joinToString(", "))
        }
    }
    InfoStrip(facts, Modifier.tourTarget(TourIds.GAME_INFO)) { place ->
        val measures = lastRun?.let { measures(it) }.orEmpty()
        if (flags.installed && measures.isNotEmpty()) {
            MeasureRow(measures, place)
        } else {
            val (icon, title, text) = when {
                content.incompatible != null -> Triple(Icons.Filled.Close, R.string.game_perf_none_title, R.string.game_perf_none_incompatible)
                content.install.stage != null -> Triple(Icons.Filled.Download, R.string.game_perf_soon_title, R.string.game_perf_soon_text)
                !flags.installed || page.lastPlayed == null -> Triple(Icons.Outlined.Speed, R.string.game_perf_never_title, R.string.game_perf_never_text)
                else -> Triple(Icons.Outlined.Speed, R.string.game_perf_none_title, R.string.game_perf_none_unmeasured)
            }
            StripNote(icon, stringResource(title), stringResource(text), place)
        }
    }
}

/** A date of the catalog (`2024-11-07`) as the language writes it, or null when it cannot be read. */
@Composable
private fun releaseDate(value: String): String? {
    val locale = LocalConfiguration.current.locales[0]
    return runCatching { LocalDate.parse(value.take(10)).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)) }.getOrNull()
}

/** The frame rate, the image and the memory of the last run, each only when the run measured it. */
@Composable
private fun measures(run: LastRun): List<Measure> {
    val stats = run.stats
    val list = mutableListOf<Measure>()
    if (stats.hasFrameRate) {
        // A game with space warp hands over half of the frames the screen shows: what the player sees is the rate shown, which is what is read here.
        val shown = stats.shownMedian.coerceAtMost(stats.fpsTarget)
        val share = shown.toFloat() / stats.fpsTarget
        val tip = stringResource(R.string.game_run_tip_rate) + if (stats.usesSpaceWarp) " · " + stringResource(R.string.game_run_space_warp) else ""
        list += Measure(stringResource(R.string.game_perf_rate, shown), stringResource(R.string.game_perf_rate_of, stats.fpsTarget), rateColor(share), share, tip)
    }
    stats.shownImage?.let { (width, height) ->
        val size = stringResource(R.string.game_run_image_plain, width, height)
        val percent = run.resolutionPercent
        list += Measure(
            percent?.let { stringResource(R.string.game_perf_percent, it) } ?: size,
            stringResource(R.string.game_perf_image), KindBlue, percent?.let { it / FULL_RESOLUTION_PERCENT },
            stringResource(R.string.game_run_tip_image) + " · " + size,
        )
    }
    if (stats.peakMemoryMb > 0) {
        // The bar is the game's share of what it held and what the device still had free: the fuller, the nearer to being killed.
        val share = if (stats.minFreeMb >= 0) stats.peakMemoryMb.toFloat() / (stats.peakMemoryMb + stats.minFreeMb) else null
        val tip = stringResource(R.string.game_run_tip_memory) +
            if (stats.minFreeMb >= 0) " · " + stringResource(R.string.game_run_memory_free_short, megabytes(stats.minFreeMb)) else ""
        list += Measure(megabytes(stats.peakMemoryMb), stringResource(R.string.game_perf_memory), share?.let { memoryColor(it) } ?: KindBlue, share, tip)
    }
    return list
}

/** A memory in megabytes of 1024 kilobytes, as the log of the game counts it (the system's own formatter counts in thousands), in gigabytes from a thousand of them. */
@Composable
internal fun megabytes(value: Int): String =
    if (value >= 1000) stringResource(R.string.game_run_gb, value / 1024.0) else stringResource(R.string.game_run_mb, value)

@Composable
internal fun durationText(minutes: Int): String = when {
    minutes <= 0 -> stringResource(R.string.game_duration_none)
    minutes < 60 -> stringResource(R.string.game_duration_minutes, minutes)
    else -> stringResource(R.string.game_duration_hours, minutes / 60, minutes % 60)
}
