package app.gameport.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.model.CompatCounts
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.CompatReport
import app.gameport.core.model.CompatRow
import app.gameport.core.model.CompatRows
import app.gameport.core.model.CompatScope
import app.gameport.core.model.CompatTurn
import app.gameport.core.model.Verdict

private val IncompatibleRed = Color(0xFFE57373)

/**
 * A game's label opened up: why it is known not to run when it is, then what the players reported, one line for each model of device, answer and version of GamePort
 * ("3 players, Quest 3, GamePort 0.8.2, compatible"), the lines of the device in hand first. [reports] are the lines the relay lists; until they are read, the totals of
 * each model in [counts] give the same lines without a version. [deviceModel] is what the device calls itself (`Build.MODEL`): its line is the one of this model, named as the relay names it.
 */
@Composable
fun CompatDetailDialog(
    scope: CompatScope? = null,
    counts: CompatCounts?,
    reports: List<CompatReport>?,
    turn: CompatTurn?,
    deviceKind: String,
    deviceModel: String?,
    appVersion: String,
    incompatibleTitle: String?,
    incompatibleText: String?,
    onDismiss: () -> Unit,
) {
    val all = CompatRows.of(reports, counts, deviceKind, deviceModel)
    // The lines are the ones the verdict rests on: the device in hand when its own model gave the verdict, the kind of device when that did. A button lets the rest be seen.
    val narrowed = when (scope) {
        CompatScope.MODEL -> all.filter { it.mine }
        CompatScope.KIND -> all.filter { it.kind == deviceKind }
        else -> all
    }
    var showingAll by remember { mutableStateOf(false) }
    // What the window opens on: how steadily the game ran, for each model and frame rate (the newest version's figure). The reports themselves are one button away.
    val meters = narrowed.ifEmpty { all }
        .filter { it.perf.isNotEmpty() }
        .groupBy { (it.name ?: "") to it.kind }
        .map { (model, rows) -> Triple(model, rows.first().mine, rows.flatMap { it.perf }.distinctBy { it.target }.sortedByDescending { it.pct }) }
    val rows = if (showingAll || narrowed.isEmpty()) all else narrowed
    val summary = meters.isNotEmpty() && !showingAll
    val canWiden = meters.isNotEmpty() || (narrowed.isNotEmpty() && narrowed.size < all.size)
    val shownTurn = turn ?: counts?.devices?.get(deviceKind)?.turn
    BackdropDialog(
        onDismissRequest = onDismiss,
        title = { TiledDialogTitle(Icons.Filled.Groups, stringResource(R.string.compat_detail_players)) },
        minWidth = WindowWidth,
        maxWidth = WindowWidth,
        padding = WindowPadding,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (incompatibleTitle != null && incompatibleText != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(incompatibleTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = IncompatibleRed)
                        Text(incompatibleText.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(R.string.compat_detail_device_line, all.firstOrNull { it.mine && it.name != null }?.name ?: deviceName(deviceKind, mine = true), appVersion),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        turnWords(shownTurn)?.let { Text(it.first, style = MaterialTheme.typography.labelMedium, color = it.second) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (summary) {
                        meters.forEach { (model, mine, perf) -> ModelMeters(model.first.ifEmpty { deviceName(model.second, mine) }, model.second, perf) }
                    } else if (rows.isEmpty()) {
                        Text(stringResource(R.string.compat_detail_nobody), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        rows.forEach { ReportRow(it) }
                    }
                }
            }
        },
        pinned = {
            SharedDialogButtons(
                buildList<@Composable (Modifier) -> Unit> {
                    if (canWiden) add {
                        PillButton(
                            stringResource(if (showingAll) R.string.compat_detail_see_mine else R.string.compat_detail_see_all),
                            if (showingAll) Icons.Filled.FilterList else Icons.AutoMirrored.Filled.List,
                            { showingAll = !showingAll },
                            it,
                            kind = ButtonKind.PRIMARY,
                            height = WindowButtonHeight,
                        )
                    }
                    add { PillButton(stringResource(R.string.compat_detail_close), Icons.Filled.Close, onDismiss, it, height = WindowButtonHeight) }
                },
            )
        },
    )
}

/** The level a player's answer stands for: its mark and its colour are the ones of the labels. */
private fun levelOf(verdict: Verdict): CompatLevel = when (verdict) {
    Verdict.WORKS -> CompatLevel.WORKS
    Verdict.OFFLINE_ONLY -> CompatLevel.OFFLINE_ONLY
    Verdict.FAILS -> CompatLevel.FAILS
}

/** One line: the mark of the answer, the model and the version of GamePort, then the answer in its colour and how many players gave it. The device in hand has an outline. */
@Composable
private fun ReportRow(row: CompatRow) {
    val level = levelOf(row.verdict)
    val (colour, _, _) = mark(level)
    val shape = RoundedCornerShape(12.dp)
    val words = stringResource(
        when (row.verdict) {
            Verdict.WORKS -> R.string.compat_row_works
            Verdict.OFFLINE_ONLY -> R.string.compat_row_offline_only
            Verdict.FAILS -> R.string.compat_row_fails
        },
    )
    // What goes under the line: what the players ticked as going wrong, and the version from which it may be solved.
    val symptoms = row.symptoms.take(MAX_SYMPTOMS).map { symptomLabel(it).replaceFirstChar { c -> c.lowercase() } }
    val maybeFixed = row.fixedSince?.let { stringResource(R.string.compat_row_maybe_fixed, it) }
    Column(
        Modifier
            .fillMaxWidth()
            // Tinted by the answer, with a stripe of its colour; the device in hand is tinted more.
            .clip(shape)
            .background(colour.copy(alpha = if (row.mine) 0.18f else 0.10f))
            .drawBehind { drawRect(colour, size = Size(STRIPE.toPx(), size.height)) }
            .padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompatMark(level, 22.dp)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.name ?: deviceName(row.kind, row.mine),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (row.mine) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            row.version?.let {
                Text(stringResource(R.string.compat_row_version, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Text(words, style = MaterialTheme.typography.labelLarge, color = colour, maxLines = 1)
        Text(
            pluralStringResource(R.plurals.compat_row_players, row.count, row.count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
    if (symptoms.isNotEmpty() || maybeFixed != null) {
        Row(Modifier.padding(start = 32.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (symptoms.isNotEmpty()) Text(symptoms.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (maybeFixed != null) Text(maybeFixed, style = MaterialTheme.typography.labelSmall, color = FixedGreen)
        }
    }
    row.perf.forEach { PerfLine(it, Modifier.padding(start = 32.dp)) }
    }
}

/** How many of the symptoms ticked for a line are told: the most said ones, so a line stays one or two lines high. */
private const val MAX_SYMPTOMS = 3

private val STRIPE = 4.dp

private val FixedGreen = Color(0xFF66BB6A)

/** The turn of the game for a kind of device in a few words and the colour that goes with it, or null when the history says nothing. */
@Composable
private fun turnWords(turn: CompatTurn?): Pair<String, Color>? {
    val fixedIn = turn?.fixedIn
    val stillIn = turn?.stillIn
    return when {
        turn == null -> null
        turn.regression -> stringResource(R.string.compat_turn_broke, turn.brokeIn.orEmpty()) to IncompatibleRed
        fixedIn != null && stillIn != null -> stringResource(R.string.compat_turn_fixed_still, fixedIn, stillIn) to FixedGreen
        fixedIn != null -> stringResource(R.string.compat_turn_fixed, fixedIn) to FixedGreen
        else -> null
    }
}
