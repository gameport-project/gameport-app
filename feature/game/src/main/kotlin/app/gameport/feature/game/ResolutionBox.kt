package app.gameport.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AccentSlider
import app.gameport.core.designsystem.component.PillTabs
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.settings.EyeSides
import app.gameport.core.model.PerformanceTuning

/** The amber of the mark that shows the default on the slider. */
private val DefaultMark = Color(0xFFFFC107)

/**
 * The image size, in two modes. Default asks for no size at all: the game draws what it draws, and the page says so and shows no size. Custom is a slider from 70 % of the screen's resolution for one eye to the largest step that fits (see [PerformanceTuning.maxPercent]): the
 * size chosen is the size drawn. Under them, the screen's resolution and the one of the image, and in orange what the last session showed when the game drew another size than chosen.
 */
@Composable
internal fun ResolutionBox(percent: Int, eyeSides: EyeSides, onChosen: (Int) -> Unit, cap: Int? = null, rate: Int = 0, lastRun: LastRun? = null) {
    val custom = percent != PerformanceTuning.DEFAULT_RESOLUTION
    val screen = eyeSides.screen
    val shown = if (custom) screen?.let { PerformanceTuning.scaledSizes(it.first, it.second, percent) } else null
    val min = PerformanceTuning.MIN_RESOLUTION.toFloat()
    val maxStep = minOf(cap ?: PerformanceTuning.MAX_RESOLUTION, PerformanceTuning.maxPercent(screen))
    val max = maxStep.toFloat()
    SettingCard(
        stringResource(R.string.gameperf_resolution),
        text = if (screen != null) stringResource(R.string.gameperf_resolution_legend, PerformanceTuning.CUSTOM_START, screen.first, screen.second)
        else stringResource(R.string.gameperf_resolution_legend_no_screen, PerformanceTuning.CUSTOM_START),
        icon = Icons.Filled.AspectRatio,
        tint = KindBlue,
    ) {
        PillTabs(
            listOf(stringResource(R.string.gameperf_resolution_default), stringResource(R.string.gameperf_resolution_custom)),
            if (custom) 1 else 0,
            { index ->
                if (index == 0 && custom) onChosen(PerformanceTuning.DEFAULT_RESOLUTION)
                if (index == 1 && !custom) onChosen(minOf(PerformanceTuning.CUSTOM_START, maxStep))
            },
            Modifier.fillMaxWidth().widthIn(max = 360.dp),
            height = 48.dp,
        )
        if (custom) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccentSlider(
                    value = percent.toFloat().coerceIn(min, max),
                    // The value goes to the nearest step of 5 %.
                    onValueChange = { onChosen(PerformanceTuning.sliderChoice(it, max.toInt())) },
                    valueRange = min..max,
                    modifier = Modifier.weight(1f),
                )
                Text("$percent %", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 72.dp))
            }
        } else {
            Text(stringResource(R.string.gameperf_resolution_default_note), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        // Sizes are only shown for a size chosen: with the default none is asked, and none is told.
        if (custom) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SizeTile(Modifier.weight(1f), stringResource(R.string.gameperf_resolution_screen), screen, emphasised = false)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                SizeTile(Modifier.weight(1f), stringResource(R.string.gameperf_resolution_shown), shown, emphasised = true)
            }
            Text(stringResource(R.string.gameperf_resolution_per_eye), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
        if (cap != null) Text(stringResource(R.string.gameperf_resolution_capped, rate, cap), color = CompatOrange, style = MaterialTheme.typography.bodySmall)
        // Only on a fact: the last session, with the same size chosen as now, drew another one.
        lastRun?.drewOther?.takeIf { custom && it.second == shown }?.let { (drawn, chosen) ->
            Text(stringResource(R.string.gameperf_resolution_drew_other, drawn.first, drawn.second, chosen.first, chosen.second), color = CompatOrange, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * The image size now, as a percentage of the screen's: the choice, or with the default the size the game drew by itself in its last measured session ([own]), or the size the
 * system recommends when that was never measured (only to judge whether a smaller screen mode needs a smaller image, never shown as a size drawn).
 */
internal fun currentPercent(percent: Int, eyeSides: EyeSides, own: Pair<Int, Int>?): Int {
    if (percent != PerformanceTuning.DEFAULT_RESOLUTION) return percent
    val screen = eyeSides.screen ?: return 100
    val width = own?.first ?: eyeSides.recommended?.first ?: return 100
    return width * 100 / screen.first
}

/** A size in pixels under its name: the screen's quiet, the image drawn lit with the amber; [missing] in place of a size that is not known. */
@Composable
private fun SizeTile(modifier: Modifier, label: String, size: Pair<Int, Int>?, emphasised: Boolean, missing: String = "—") {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.clip(shape)
            .background(if (emphasised) DefaultMark.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (emphasised) DefaultMark.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.16f), shape)
            .padding(horizontal = 12.dp, vertical = 3.dp),
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        Text(size?.let { "${it.first} × ${it.second}" } ?: missing, color = if (emphasised) DefaultMark else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)
    }
}
