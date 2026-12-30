package app.gameport.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.model.CompatCounts
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.CompatPerf
import app.gameport.core.model.CompatRows
import app.gameport.core.model.CompatRules
import app.gameport.core.model.DeviceCounts

/** What the players of one kind of device said: the kind, its verdict when there is an answer, and the numbers. */
@Composable
fun DeviceLine(counts: CompatCounts, kind: String, own: DeviceCounts, mine: Boolean, trailing: (@Composable () -> Unit)? = null) {
    val verdict = CompatRules.of(counts, kind)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (mine) stringResource(R.string.compat_this_device, deviceName(kind, mine = true)) else deviceName(kind),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            when {
                // The label of the card or the page already says it for the device in hand.
                verdict != null && !mine -> {
                    val (colour, glyph, label) = mark(verdict.level)
                    CompatGlyph(glyph, colour, height = 14.dp)
                    Text(stringResource(label), color = colour, style = MaterialTheme.typography.labelMedium)
                }
            }
            trailing?.invoke()
        }
        // Few answers: the verdict is shown, and said to be possibly unreliable under the name, where it has the whole width, not beside it.
        if (verdict == null) Text(stringResource(R.string.compat_few), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        else if (verdict.unreliable) FewAnswersNote(stringResource(R.string.compat_unreliable))
        // Only the answers that exist: "0 did not work" is not worth a word.
        val parts = listOfNotNull(
            own.works.takeIf { it > 0 }?.let { stringResource(R.string.compat_count_works, it) },
            own.offlineOnly.takeIf { it > 0 }?.let { stringResource(R.string.compat_count_offline_only, it) },
            own.fails.takeIf { it > 0 }?.let { stringResource(R.string.compat_count_fails, it) },
        )
        if (parts.isNotEmpty()) {
            Text(parts.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        // What players say went wrong, when some did: the reason behind a verdict.
        own.reported().takeIf { it.isNotEmpty() }?.let { reported ->
            Text(
                stringResource(R.string.compat_reported, reported.map { (symptom, n) -> "${symptomLabel(symptom).replaceFirstChar { c -> c.lowercase() }} ($n)" }.joinToString(", ")),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (own.worksOffline > 0) {
            Text(
                pluralStringResource(R.plurals.compat_offline_tried, own.worksOffline, own.worksOffline),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        // How steadily the game ran for each model that has figures, the model with the most answers first: the same sentences as in the details of a game.
        own.models.entries.filter { it.value.perf.isNotEmpty() }
            .sortedByDescending { it.value.works + it.value.offlineOnly + it.value.fails }
            .forEach { (model, figures) ->
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(CompatRows.shortName(figures.name) ?: model, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    figures.perf.forEach { PerfLine(it, Modifier.padding(start = 14.dp)) }
                }
            }
    }
}

/**
 * How steadily the game ran at one frame rate, in one sentence: the words of the level in its colour, then the share of the play time that held the rate and how many players
 * said so. A model can have a sentence for each rate, since players can run the same game at 72, 90 or 120 frames a second. Shared by the details of a game and the page of
 * compatibility, so both say it the same way.
 */
@Composable
fun PerfLine(perf: CompatPerf, modifier: Modifier = Modifier) {
    val (colour, _, _) = mark(perf.level)
    val head = stringResource(
        when (perf.level) {
            CompatLevel.WORKS -> R.string.compat_perf_good
            CompatLevel.MIXED -> R.string.compat_perf_mid
            else -> R.string.compat_perf_low
        },
        perf.target,
    )
    val detail = pluralStringResource(R.plurals.compat_perf_detail, perf.n, perf.pct, perf.n)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colour, fontWeight = FontWeight.SemiBold)) { append(head) }
            append(" ")
            append(detail)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
