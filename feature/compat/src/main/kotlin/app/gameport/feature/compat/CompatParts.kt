package app.gameport.feature.compat

import app.gameport.core.designsystem.component.mark
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Icon
import app.gameport.core.designsystem.component.PageHeader
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.model.CompatCounts
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.CompatPerf
import app.gameport.core.model.CompatRows
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import app.gameport.core.designsystem.component.FewAnswersNote
import app.gameport.core.model.CompatRules
import app.gameport.core.designsystem.component.symptomLabel
import app.gameport.core.model.DeviceCounts

/** The colour of the mark in the header: the orange of the compatibility labels. */
private val HeaderOrange = Color(0xFFFFB74D)

/** The header of the page of the table: the wrench of the compatibility options in the colour of the labels. */
@Composable
internal fun CompatHeader(onBack: () -> Unit, subtitle: String) {
    PageHeader(onBack, stringResource(R.string.compat_title), subtitle, tour = app.gameport.core.model.TourKind.COMPAT_TABLE) {
        app.gameport.core.designsystem.icon.CompatToolsIcon(size = 52.dp)
    }
}

/** The kinds of device in the order they are listed, after the one in hand. */
private val ORDER = listOf("quest", "pico", "samsung", "phone", "tablet", "other")

/** The kinds of device that have answers for [counts], the one in hand [deviceKind] first, then the others in a fixed order. */
internal fun devicesOf(counts: CompatCounts, deviceKind: String, withOwn: Boolean = true): List<Pair<String, DeviceCounts>> {
    val all = counts.devices.toMutableMap()
    // The device in hand always has its line, even when nobody with the same kind of device answered.
    if (withOwn && deviceKind !in all) all[deviceKind] = DeviceCounts(works = 0, fails = 0)
    return all.entries.sortedBy { (kind, _) -> if (kind == deviceKind) -1 else ORDER.indexOf(kind).let { if (it < 0) ORDER.size else it } }.map { it.key to it.value }
}
