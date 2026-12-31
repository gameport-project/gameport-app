package app.gameport.feature.ports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Vrpano
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.DeviceCompat
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.StateChip
import app.gameport.core.designsystem.theme.MenuViolet
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.WarnAmber
import java.util.Locale

/** The room between two cards of a section. */
internal val CARD_GAP = 10.dp

/** The headsets the port is for, a card for each brand. */
@Composable
internal fun DevicesSection(entry: PortEntry, ui: PortUi) {
    val language = Locale.getDefault().language
    SectionHeader(stringResource(R.string.port_compat_title), icon = Icons.Outlined.Vrpano, color = MenuViolet)
    CardColumns(entry.manifest.compat, minCardWidth = 320.dp, maxColumns = 2) { compat, modifier -> DeviceCard(compat, ui, language, modifier) }
}

/** [items] as cards side by side, as many as have [minCardWidth] (up to [maxColumns]), the cards of one line as tall as each other. */
@Composable
internal fun <T> CardColumns(items: List<T>, minCardWidth: Dp, maxColumns: Int, card: @Composable (T, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (((maxWidth + CARD_GAP) / (minCardWidth + CARD_GAP)).toInt()).coerceIn(1, maxColumns).coerceAtMost(maxOf(items.size, 1))
        Column(verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                    row.forEach { card(it, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A brand of headset, how sure it is that the port runs on it, the models it is announced or checked for (this one in green). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceCard(compat: DeviceCompat, ui: PortUi, language: String, modifier: Modifier) {
    val verified = compat.level == "verified"
    GlassCard(modifier, padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(brandName(compat.family)), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            StateChip(stringResource(if (verified) R.string.port_level_checked else R.string.port_level_announced), if (verified) OkGreen else WarnAmber, outlined = true)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (compat.models.isEmpty()) Model(stringResource(R.string.models_all), false) else compat.models.forEach {
                Model(it, compat.family == ui.deviceFamily && it.equals(ui.deviceModel, ignoreCase = true))
            }
        }
        if (verified && !compat.verifiedOn.isNullOrEmpty()) Note(stringResource(R.string.level_verified, compat.verifiedOn.orEmpty()))
        compat.note.inLanguage(language).takeIf { it.isNotEmpty() }?.let { Note(it) }
    }
}

@Composable
private fun Model(name: String, here: Boolean) = GlassChip(
    name, accent = if (here) OkGreen else null, contentColor = if (here) OkGreen else MaterialTheme.colorScheme.onSurface,
    verticalPadding = 4.dp, textStyle = MaterialTheme.typography.labelMedium,
)

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
