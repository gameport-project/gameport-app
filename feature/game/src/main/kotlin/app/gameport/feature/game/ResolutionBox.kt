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
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import app.gameport.core.designsystem.component.GlassSlider
import app.gameport.core.designsystem.component.SegmentedPills
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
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
    Column(Modifier.fillMaxWidth().glass(Shapes.Card).padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The title, and the two modes at the far end.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AspectRatio, contentDescription = null, tint = KindBlue, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.gameperf_resolution), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            SegmentedPills(
                listOf(false, true),
                custom,
                { stringResource(if (it) R.string.gameperf_resolution_custom else R.string.gameperf_resolution_default) },
                { chosen ->
                    if (!chosen && custom) onChosen(PerformanceTuning.DEFAULT_RESOLUTION)
                    if (chosen && !custom) onChosen(minOf(PerformanceTuning.CUSTOM_START, maxStep))
                },
            )
        }
        Text(
            if (screen != null) stringResource(R.string.gameperf_resolution_legend, PerformanceTuning.CUSTOM_START, screen.first, screen.second)
            else stringResource(R.string.gameperf_resolution_legend_no_screen, PerformanceTuning.CUSTOM_START),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (custom) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                GlassSlider(
                    value = percent.coerceIn(PerformanceTuning.MIN_RESOLUTION, maxStep),
                    // The value goes to the nearest step of 5 %.
                    onValueChange = { onChosen(PerformanceTuning.sliderChoice(it.toFloat(), max.toInt())) },
                    modifier = Modifier.weight(1f),
                    range = PerformanceTuning.MIN_RESOLUTION..maxStep,
                    color = KindBlue,
                    // Where the size of the screen itself stands.
                    mark = 100,
                )
                Text("$percent %", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.widthIn(min = 48.dp))
            }
        } else {
            Text(stringResource(R.string.gameperf_resolution_default_note), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        // Sizes are only shown for a size chosen: with the default none is asked, and none is told.
        if (custom) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SizeTile(Icons.Filled.Monitor, stringResource(R.string.gameperf_resolution_screen), screen, emphasised = false)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                SizeTile(Icons.Filled.Image, stringResource(R.string.gameperf_resolution_shown), shown, emphasised = true)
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
private fun SizeTile(icon: ImageVector, label: String, size: Pair<Int, Int>?, emphasised: Boolean, missing: String = "—") {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.clip(shape)
            .background(if (emphasised) DefaultMark.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (emphasised) DefaultMark.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.16f), shape)
            .heightIn(min = 60.dp).padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (emphasised) DefaultMark else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
        Column {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text(size?.let { "${it.first} × ${it.second}" } ?: missing, color = if (emphasised) DefaultMark else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
    }
}
