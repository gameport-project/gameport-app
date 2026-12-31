package app.gameport.feature.compat

import app.gameport.core.designsystem.component.PageHeader
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.model.CompatCounts
import app.gameport.core.model.DeviceCounts

/** The header of the page of the table: the wrench of the compatibility options in the colour of the labels. */
@Composable
internal fun CompatHeader(onBack: () -> Unit, subtitle: String) {
    PageHeader(stringResource(R.string.compat_title), onBack, subtitle = subtitle, tour = app.gameport.core.model.TourKind.COMPAT_TABLE) {
        app.gameport.core.designsystem.icon.CompatToolsIcon(size = 44.dp)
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
