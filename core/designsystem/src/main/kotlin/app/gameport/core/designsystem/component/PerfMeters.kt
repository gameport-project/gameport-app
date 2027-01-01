package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Vrpano
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.CompatPerf

/** How steadily a game ran on one model: its name, then one meter for each frame rate, the steadiest first. */
@Composable
internal fun ModelMeters(name: String, kind: String, perf: List<CompatPerf>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (kind == "phone" || kind == "tablet") Icons.Outlined.PhoneAndroid else Icons.Outlined.Vrpano, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        perf.forEach { Meter(it) }
    }
}

/** One frame rate, tinted by how steady it was: the rate in large, the words and the share of the play time over its bar, then how many players. */
@Composable
private fun Meter(perf: CompatPerf) {
    val (colour, _, _) = mark(perf.level)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colour.copy(alpha = 0.12f))
            .drawBehind { drawRect(colour, size = Size(4.dp.toPx(), size.height)) }
            .padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.compat_meter_rate, perf.target), Modifier.widthIn(min = 66.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colour)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val words = when (perf.level) {
                    CompatLevel.WORKS -> R.string.compat_meter_good
                    CompatLevel.MIXED -> R.string.compat_meter_mid
                    else -> R.string.compat_meter_low
                }
                Text(stringResource(words), style = MaterialTheme.typography.labelMedium)
                Text("${perf.pct} %", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colour)
            }
            Box(Modifier.fillMaxWidth().height(5.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth((perf.pct / 100f).coerceIn(0f, 1f)).height(5.dp).background(colour))
            }
        }
        Text(pluralStringResource(R.plurals.compat_row_players, perf.n, perf.n), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
