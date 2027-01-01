@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.gameport.feature.compat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CautionNote
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.DeviceLine
import app.gameport.core.designsystem.component.StateChip
import app.gameport.core.designsystem.component.VerdictChip
import app.gameport.core.designsystem.component.deviceName
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.component.mark
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.CompatPerf
import app.gameport.core.model.CompatRows
import app.gameport.core.model.CompatRules
import app.gameport.core.model.DeviceCounts
import app.gameport.core.designsystem.R as DesignR

/**
 * A game of the table. Folded, it says what the players of the device in hand think of it in a few marks; unfolded, the numbers in words for that device and then for the others.
 */
@Composable
internal fun CompatCard(entry: CompatEntry, deviceKind: String, modifier: Modifier, first: Boolean = false, onClick: () -> Unit) {
    val shape = Shapes.Card
    val appId = entry.counts.appId
    var unfolded by rememberSaveable(appId) { mutableStateOf(false) }
    val verdict = CompatRules.of(entry.counts, deviceKind)
    val devices = devicesOf(entry.counts, deviceKind)
    val own = devices.firstOrNull { it.first == deviceKind }?.second
    Column(
        modifier
            .then(if (first) Modifier.tourTarget(TourIds.TABLE_CARD) else Modifier)
            .focusRing(shape)
            .glass(shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverThumb(entry.art, width = 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    entry.name ?: stringResource(R.string.compat_unknown_game, appId),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.compat_answers, entry.players, entry.players) + " · " + deviceName(deviceKind, mine = true),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                ShareBar(own, verdict?.let { mark(it.level).first })
            }
        }
        // Few answers: said here, folded or not.
        if (verdict == null) Text(stringResource(DesignR.string.compat_few), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        else if (verdict.unreliable) CautionNote(stringResource(DesignR.string.compat_unreliable))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { if (verdict != null) VerdictChip(verdict.level, deviceKind, small = true) }
            CircleButton(
                if (unfolded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                stringResource(if (unfolded) R.string.compat_hide_others else R.string.compat_show_others),
                { unfolded = !unfolded },
                if (first) Modifier.tourTarget(TourIds.TABLE_UNFOLD) else Modifier,
                size = 36.dp,
            )
        }
        if (unfolded) {
            devices.forEach { (kind, numbers) -> DeviceLine(entry.counts, kind, numbers, mine = kind == deviceKind) }
        } else {
            ModelChips(own)
        }
    }
}

/** The share of the players of the device in hand for whom the game works, in the colour of the verdict. */
@Composable
private fun ShareBar(own: DeviceCounts?, colour: Color?) {
    val answers = own?.let { it.works + it.offlineOnly + it.fails } ?: 0
    val share = if (answers > 0) (own!!.works + own.offlineOnly).toFloat() / answers else 0f
    Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(6.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.16f))) {
        // A game that works for nobody still shows its colour.
        if (answers > 0 && colour != null) Box(Modifier.fillMaxWidth(share.coerceAtLeast(0.08f)).fillMaxHeight().background(colour))
    }
}

/** For each model with figures, the best it did: the steadiest level, at its highest frame rate. */
@Composable
private fun ModelChips(own: DeviceCounts?) {
    val best = own?.models.orEmpty().entries
        .sortedByDescending { it.value.works + it.value.offlineOnly + it.value.fails }
        .mapNotNull { (model, figures) ->
            val top: CompatPerf = figures.perf.sortedWith(compareBy<CompatPerf> { it.level.ordinal }.thenByDescending { it.target }).firstOrNull() ?: return@mapNotNull null
            (CompatRows.shortName(figures.name) ?: model) to top
        }
    if (best.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        best.forEach { (model, perf) -> StateChip(stringResource(R.string.compat_model_rate, model, perf.target), mark(perf.level).first) }
    }
}
