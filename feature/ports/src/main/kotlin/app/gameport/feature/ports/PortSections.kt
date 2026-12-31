package app.gameport.feature.ports

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.catalog.DeviceCompat
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.inLanguage
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.ports.Provided
import java.util.Locale

/** Who made the port and under what terms, on one strip. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortFacts(entry: PortEntry) {
    val manifest = entry.manifest
    val author = manifest.author.takeIf { it.isNotBlank() }
    if (author == null && manifest.license == null) return
    GlassCard(Modifier.fillMaxWidth()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            author?.let { Text(stringResource(R.string.port_author, it), style = MaterialTheme.typography.bodyMedium) }
            manifest.license?.let { Text(stringResource(R.string.port_license, it), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** One titled block of the page. */
@Composable
internal fun PortCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
internal fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** What only the player can bring, and is not known to be there: what it is, and where it goes. */
@Composable
internal fun ToProvideCard(ui: PortUi, entry: PortEntry) {
    if (!ui.canOpen || ui.toProvide.isEmpty()) return
    val language = Locale.getDefault().language
    val data = entry.manifest.data ?: return
    val names = ui.toProvide.map { it.source.label.inLanguage(language).ifEmpty { it.source.id } }
    val choice = ui.toProvide.size > 1 && ui.toProvide.all { it.source.id in data.anyOf }
    val path = data.destination?.path.orEmpty()
    PortCard(stringResource(R.string.port_provide_title)) {
        Text(
            if (choice) stringResource(R.string.port_provide_one_of, names.joinToString()) else stringResource(R.string.port_provide_text, names.joinToString()),
            style = MaterialTheme.typography.bodyMedium,
        )
        Quiet(
            when {
                data.destination?.strategy == "app-picker" -> stringResource(R.string.port_provide_picker)
                data.destination?.strategy == "adb-only" -> stringResource(R.string.port_provide_computer, path)
                path.isNotEmpty() -> stringResource(R.string.port_provide_folder, path)
                else -> stringResource(R.string.port_provide_unknown)
            },
        )
        if (path.isNotEmpty() && data.destination?.strategy != "adb-only" && ui.toProvide.any { it.state == Provided.UNKNOWN }) {
            Quiet(stringResource(R.string.port_provide_unknown))
        }
    }
}

/** What the catalog says is to be done in the port itself, before or at its first start. */
@Composable
internal fun HintsCard(entry: PortEntry) {
    val language = Locale.getDefault().language
    val hints = entry.manifest.post.map { it.hint.inLanguage(language) }.filter { it.isNotBlank() }
    if (hints.isEmpty()) return
    PortCard(stringResource(R.string.port_hints_title)) { hints.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) } }
}

/** Where the files of the games go, and how much room they take. */
@Composable
internal fun DestinationCard(entry: PortEntry) {
    val data = entry.manifest.data ?: return
    val destination = data.destination ?: return
    PortCard(stringResource(R.string.port_where)) {
        Text(stringResource(strategyText(destination.strategy)), style = MaterialTheme.typography.bodyMedium)
        destination.path?.let { Quiet(it) }
        data.estimatedSizeBytes?.let { Quiet(stringResource(R.string.port_size, Formatter.formatFileSize(LocalContext.current, it))) }
    }
}

/** The headsets the port is for, a card for each brand. */
@Composable
internal fun DevicesSection(entry: PortEntry) {
    val language = Locale.getDefault().language
    SectionHeader(stringResource(R.string.port_compat_title))
    CardColumns(entry.manifest.compat, minCardWidth = 300.dp) { compat, modifier -> DeviceCard(compat, language, modifier) }
}

/** What the port is. */
@Composable
internal fun AboutCard(entry: PortEntry) {
    val manifest = entry.manifest
    val language = Locale.getDefault().language
    PortCard(stringResource(R.string.port_about)) {
        Text(manifest.description.inLanguage(language), style = MaterialTheme.typography.bodyMedium)
        manifest.links.repo?.let { Quiet(stringResource(R.string.port_page, it)) }
        manifest.media.credit.takeIf { it.isNotEmpty() }?.let { Quiet(it.inLanguage(language)) }
    }
}

/** [items] as cards side by side where each has [minCardWidth], else one under the other. */
@Composable
internal fun <T> CardColumns(items: List<T>, minCardWidth: Dp, card: @Composable (T, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= minCardWidth * 2 + Dimens.BlockGap) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
            items.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                    row.forEach { card(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A brand of headset in its color, the models of that brand it is announced or checked for, and how sure that is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceCard(compat: DeviceCompat, language: String, modifier: Modifier) {
    GlassCard(modifier) {
        BrandChip(compat.family)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (compat.models.isEmpty()) GlassChip(stringResource(R.string.models_all)) else compat.models.forEach { GlassChip(it) }
        }
        val verified = compat.level == "verified"
        Text(
            if (verified) stringResource(R.string.level_verified, compat.verifiedOn.orEmpty()) else stringResource(R.string.level_announced),
            style = MaterialTheme.typography.bodySmall,
            color = if (verified) PortColors.Verified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        compat.note.inLanguage(language).takeIf { it.isNotEmpty() }?.let { Quiet(it) }
    }
}

private fun strategyText(strategy: String): Int = when (strategy) {
    "free-folder" -> R.string.where_free_folder
    "obb-folder" -> R.string.where_obb_folder
    "root-folder" -> R.string.where_root_folder
    "app-picker" -> R.string.where_app_picker
    else -> R.string.where_adb_only
}
