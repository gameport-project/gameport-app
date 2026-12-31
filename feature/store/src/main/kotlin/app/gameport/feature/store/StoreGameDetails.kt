package app.gameport.feature.store

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import app.gameport.core.designsystem.component.FactTile
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.GlassBorder
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.AndroidApp
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val TWO_COLUMNS_WIDTH = 640.dp
private val LANGUAGE_ROW = 34.dp

/** The share of the line the names of the languages take, against one for each of the three marks. */
private const val LANGUAGE_NAME_WEIGHT = 2.3f

/** The text of the game and its genres, straight on the page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreGameSummary(summary: String?, tags: List<String>) {
    summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (tags.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEach { GlassChip(it, textStyle = MaterialTheme.typography.labelMedium, verticalPadding = 5.dp, horizontalPadding = 9.dp) }
        }
    }
}

/** The facts and the languages: two halves side by side where there is room, one under the other on a narrow screen. */
@Composable
internal fun StoreGameDetails(app: AndroidApp) {
    Column(Modifier.tourTarget(TourIds.STOREGAME_DETAILS)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= TWO_COLUMNS_WIDTH) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                    Facts(app, Modifier.weight(1f))
                    LanguageTable(app, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                    Facts(app, Modifier.fillMaxWidth())
                    LanguageTable(app, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** The facts of the game, a tile each, two on a row, leaving out what the catalog does not say. */
@Composable
private fun Facts(app: AndroidApp, modifier: Modifier) {
    val context = LocalContext.current
    val unknown = stringResource(R.string.storegame_before_tracking)
    val modes = app.modes.mapNotNull {
        when (it) {
            "single" -> stringResource(R.string.storegame_mode_single)
            "multi" -> stringResource(R.string.storegame_mode_multi)
            "coop" -> stringResource(R.string.storegame_mode_coop)
            else -> null
        }
    }.takeIf { it.isNotEmpty() }?.joinToString(", ")
    val controller = when (app.controller) {
        "full" -> stringResource(R.string.storegame_controller_full)
        "partial" -> stringResource(R.string.storegame_controller_partial)
        else -> null
    }
    val facts = listOfNotNull(
        fact(Icons.Filled.CalendarMonth, R.string.storegame_release, app.release?.let(::dateOf)),
        fact(Icons.Filled.Android, R.string.storegame_android_since, if (app.installable) app.arrival?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: unknown else null),
        fact(Icons.Filled.SdStorage, R.string.storegame_size, app.installBytes.takeIf { it > 0 }?.let { Formatter.formatFileSize(context, it) }),
        fact(Icons.Filled.Download, R.string.storegame_download, app.downloadBytes.takeIf { it > 0 }?.let { Formatter.formatFileSize(context, it) }),
        fact(Icons.Filled.Computer, R.string.storegame_platforms, app.platforms.takeIf { it.isNotEmpty() }?.joinToString(", ") { platformName(it) }),
        fact(Icons.Filled.Groups, R.string.storegame_modes, modes),
        fact(Icons.Filled.SportsEsports, R.string.storegame_controller, controller),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        facts.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (icon, label, value) -> FactTile(icon, stringResource(label), value, Modifier.weight(1f).fillMaxHeight()) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun fact(icon: ImageVector, label: Int, value: String?): Triple<ImageVector, Int, String>? = value?.let { Triple(icon, label, it) }

/** The languages as Steam shows them: one a row, then a mark under the text (the interface), the voices and the subtitles the game has. */
@Composable
private fun LanguageTable(app: AndroidApp, modifier: Modifier) {
    GlassCard(modifier) {
        val codes = (app.languages + app.audio + app.subtitles).distinct()
        if (codes.isEmpty()) {
            // Steam gave no languages for this game: the card says so, centred, instead of staying empty.
            Text(
                stringResource(R.string.storegame_languages_missing),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            return@GlassCard
        }
        Column {
            Row(Modifier.height(LANGUAGE_ROW), verticalAlignment = Alignment.CenterVertically) {
                ColumnTitle(R.string.storegame_language, Modifier.weight(LANGUAGE_NAME_WEIGHT), TextAlign.Start)
                listOf(R.string.store_language_text, R.string.store_language_voice, R.string.store_language_subtitles).forEach {
                    ColumnTitle(it, Modifier.weight(1f), TextAlign.Center)
                }
            }
            codes.forEach { code ->
                HorizontalDivider(color = GlassBorder)
                Row(Modifier.height(LANGUAGE_ROW), verticalAlignment = Alignment.CenterVertically) {
                    Text(languageName(code), modifier = Modifier.weight(LANGUAGE_NAME_WEIGHT), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    listOf(app.languages, app.audio, app.subtitles).forEach { has ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (code in has) {
                                Box(Modifier.size(26.dp).background(OkGreen.copy(alpha = 0.22f), Shapes.Cover), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = OkGreen, modifier = Modifier.size(16.dp))
                                }
                            } else {
                                Text("\u2013", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnTitle(title: Int, modifier: Modifier, align: TextAlign) {
    Text(
        stringResource(title).uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align,
    )
}
