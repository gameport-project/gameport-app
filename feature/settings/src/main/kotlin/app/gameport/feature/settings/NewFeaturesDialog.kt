package app.gameport.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.BackdropDialog
import app.gameport.core.designsystem.GlassButton
import app.gameport.core.designsystem.KindBlue
import app.gameport.core.designsystem.PerformanceTeal
import app.gameport.core.designsystem.dialogMaxHeight

/** The two pages of the window that shows, with a picture and a few coloured lines, what the Performance and the controller pages bring. */
enum class FeaturePage { PERFORMANCE, CONTROLLERS }

private val Green = Color(0xFF4CC38A)
private val Orange = Color(0xFFFF9800)
private val Yellow = Color(0xFFFFC94D)
private val Violet = Color(0xFFB388FF)

/**
 * The window of the new pages: one page for the performance settings, one for the controllers, each with a drawing of what it looks like and short coloured lines. It is shown after
 * the news is validated, and found again in Settings > Help, so nobody passes by without seeing them.
 */
@Composable
fun NewFeaturesDialog(start: FeaturePage = FeaturePage.PERFORMANCE, onClose: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(start.ordinal) }
    val page = FeaturePage.entries[index]
    val last = index == FeaturePage.entries.lastIndex
    BackdropDialog(
        onDismissRequest = onClose,
        maxHeight = dialogMaxHeight(),
        maxWidth = 620.dp,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(page.accent().copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Icon(page.icon(), contentDescription = null, tint = page.accent(), modifier = Modifier.size(24.dp))
                }
                Text(stringResource(page.title()))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(page.subtitle()), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                when (page) {
                    FeaturePage.PERFORMANCE -> PerformanceDrawing()
                    FeaturePage.CONTROLLERS -> ControllersDrawing()
                }
                page.lines().forEach { line -> FeatureLine(line.icon, line.colour, line.title, line.text) }
            }
        },
        pinned = {
            // The dots tell where the player is among the pages.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                FeaturePage.entries.forEach { entry ->
                    val on = entry == page
                    Box(Modifier.padding(horizontal = 4.dp).size(if (on) 10.dp else 8.dp).clip(CircleShape).background(if (on) entry.accent() else Color.White.copy(alpha = 0.3f)))
                }
            }
        },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (index > 0) GlassButton(onClick = { index -= 1 }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.features_previous), maxLines = 1)
                }
                GlassButton(onClick = { if (last) onClose() else index += 1 }, modifier = Modifier.weight(1f)) {
                    Icon(if (last) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (last) R.string.features_done else R.string.features_next), maxLines = 1)
                }
            }
        },
    )
}

private class Line(val icon: ImageVector, val colour: Color, val title: Int, val text: Int)

private fun FeaturePage.accent(): Color = when (this) { FeaturePage.PERFORMANCE -> PerformanceTeal; FeaturePage.CONTROLLERS -> KindBlue }
private fun FeaturePage.icon(): ImageVector = when (this) { FeaturePage.PERFORMANCE -> Icons.Filled.Speed; FeaturePage.CONTROLLERS -> Icons.Filled.SportsEsports }
private fun FeaturePage.title(): Int = when (this) { FeaturePage.PERFORMANCE -> R.string.features_perf_title; FeaturePage.CONTROLLERS -> R.string.features_pad_title }
private fun FeaturePage.subtitle(): Int = when (this) { FeaturePage.PERFORMANCE -> R.string.features_perf_subtitle; FeaturePage.CONTROLLERS -> R.string.features_pad_subtitle }

private fun FeaturePage.lines(): List<Line> = when (this) {
    FeaturePage.PERFORMANCE -> listOf(
        Line(Icons.Filled.AspectRatio, PerformanceTeal, R.string.features_perf_size_title, R.string.features_perf_size_text),
        Line(Icons.Filled.Speed, Orange, R.string.features_perf_levels_title, R.string.features_perf_levels_text),
        Line(Icons.Filled.CleaningServices, KindBlue, R.string.features_perf_cache_title, R.string.features_perf_cache_text),
        Line(Icons.Filled.Lightbulb, Yellow, R.string.features_perf_advice_title, R.string.features_perf_advice_text),
    )
    FeaturePage.CONTROLLERS -> listOf(
        Line(Icons.Filled.SportsEsports, KindBlue, R.string.features_pad_auto_title, R.string.features_pad_auto_text),
        Line(Icons.Filled.Visibility, Green, R.string.features_pad_table_title, R.string.features_pad_table_text),
        Line(Icons.Filled.Save, Violet, R.string.features_pad_presets_title, R.string.features_pad_presets_text),
        Line(Icons.AutoMirrored.Filled.Undo, Orange, R.string.features_pad_undo_title, R.string.features_pad_undo_text),
        Line(Icons.Filled.Groups, PerformanceTeal, R.string.features_pad_community_title, R.string.features_pad_community_text),
    )
}

/** One coloured line: the round icon, a bold title, and one short sentence. */
@Composable
private fun FeatureLine(icon: ImageVector, colour: Color, title: Int, text: Int) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(colour.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colour, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = colour)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The frame around a drawing, the same glass as the cards. */
@Composable
private fun DrawingFrame(accent: Color, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = 0.06f)).border(1.dp, accent.copy(alpha = 0.5f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = { content() },
    )
}

@Composable
private fun Pill(text: String, colour: Color, filled: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.clip(shape).background(if (filled) colour.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f)).border(if (filled) 2.dp else 1.dp, if (filled) colour else Color.White.copy(alpha = 0.25f), shape).padding(horizontal = 12.dp, vertical = 5.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = if (filled) FontWeight.Bold else FontWeight.Normal, maxLines = 1) }
}

/** What the Performance page looks like: the two choices of the image size, a bar from 50 % to 200 % with the size picked, and the rates. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PerformanceDrawing() {
    DrawingFrame(PerformanceTeal) {
        Text(stringResource(R.string.features_perf_draw_size), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(stringResource(R.string.features_perf_draw_default), PerformanceTeal)
            Pill(stringResource(R.string.features_perf_draw_custom), PerformanceTeal, filled = true)
        }
        // A bar from 50 % to 200 %, the picked size marked on it.
        Box(Modifier.fillMaxWidth().height(28.dp)) {
            Box(Modifier.fillMaxWidth().height(8.dp).align(Alignment.CenterStart).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)))
            Box(Modifier.fillMaxWidth(0.62f).height(8.dp).align(Alignment.CenterStart).clip(CircleShape).background(PerformanceTeal))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(0.62f))
                Box(Modifier.size(24.dp).clip(CircleShape).background(Color.White).border(3.dp, PerformanceTeal, CircleShape))
                Spacer(Modifier.weight(0.38f))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("50 %", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("150 %", style = MaterialTheme.typography.labelLarge, color = PerformanceTeal, fontWeight = FontWeight.Bold)
            Text("200 %", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("72 Hz", Orange)
            Pill("90 Hz", Orange, filled = true)
            Pill("CPU 3", Orange)
            Pill("GPU 4", Orange)
        }
    }
}

/** One key of the game, linked or not to a control of the device: green when linked, orange when it goes nowhere. */
@Composable
private fun KeyLink(game: String, device: String?, linked: Boolean) {
    val colour = if (linked) Green else Orange
    val shape = RoundedCornerShape(10.dp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.clip(shape).background(colour.copy(alpha = 0.2f)).border(1.5.dp, colour, shape).padding(horizontal = 10.dp, vertical = 6.dp)) { Text(game, fontWeight = FontWeight.Bold) }
        Text("→", color = colour, style = MaterialTheme.typography.titleMedium)
        Box(Modifier.clip(shape).background(Color.White.copy(alpha = 0.08f)).border(1.dp, Color.White.copy(alpha = 0.3f), shape).padding(horizontal = 10.dp, vertical = 6.dp)) { Text(device ?: "✕") }
    }
}

/** What the controller page looks like: the keys of the game linked to the device's, green or orange, and the button that votes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControllersDrawing() {
    DrawingFrame(KindBlue) {
        Text(stringResource(R.string.features_pad_draw_keys), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KeyLink(stringResource(R.string.features_pad_draw_stick), stringResource(R.string.features_pad_draw_stick), linked = true)
            KeyLink(stringResource(R.string.features_pad_draw_view), "Y", linked = true)
            KeyLink("A", "A", linked = true)
            KeyLink(stringResource(R.string.features_pad_draw_grip), null, linked = false)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = PerformanceTeal, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.features_pad_draw_community), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            val shape = RoundedCornerShape(50)
            Row(
                Modifier.clip(shape).background(Color.White.copy(alpha = 0.08f)).border(1.dp, Color.White.copy(alpha = 0.3f), shape).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.ThumbUp, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.features_pad_draw_vote), modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
