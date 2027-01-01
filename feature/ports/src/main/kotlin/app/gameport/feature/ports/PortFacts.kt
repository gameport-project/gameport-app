package app.gameport.feature.ports

import app.gameport.core.designsystem.component.card.platformLongName
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.gameport.core.catalog.PortEntry
import app.gameport.core.designsystem.component.InfoStrip
import app.gameport.core.ports.availableVersion

/** Who made the port, under what terms, what files it takes and where they go, and the version on this device, on one strip. */
@Composable
internal fun PortFacts(ui: PortUi, entry: PortEntry) {
    val manifest = entry.manifest
    val data = manifest.data
    val facts = buildList {
        manifest.author.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.port_fact_author) to it) }
        add(stringResource(R.string.port_fact_license) to (manifest.license ?: stringResource(R.string.port_license_none)))
        val sources = data?.sources.orEmpty()
        val files = if (sources.isEmpty()) {
            stringResource(R.string.port_files_included)
        } else {
            val platforms = sources.map { platformLongName(it.platform) }.distinct()
            pluralStringResource(R.plurals.port_files_count, sources.size, sources.size) + " · " + platforms.joinToString()
        }
        add(stringResource(R.string.port_fact_files) to files)
        // A size nobody gave is a dash: the line keeps its place.
        add(stringResource(R.string.port_fact_app_size) to (ui.appSize?.let { Formatter.formatFileSize(LocalContext.current, it) } ?: NO_SIZE))
        if (sources.isNotEmpty()) {
            val estimated = data?.estimatedSizeBytes?.let { stringResource(R.string.port_files_size, Formatter.formatFileSize(LocalContext.current, it)) }
            val fromSteam = ui.filesAtMost?.let { stringResource(R.string.port_files_at_most, Formatter.formatFileSize(LocalContext.current, it)) }
            add(stringResource(R.string.port_fact_files_size) to (estimated ?: fromSteam ?: NO_SIZE))
        }
        val destination = data?.destination
        if (destination != null) {
            val where = when (destination.strategy) {
                "adb-only" -> stringResource(R.string.port_destination_computer)
                "app-picker" -> stringResource(R.string.port_destination_picker)
                else -> destination.path?.let { "/" + it.trimStart('/') }
            }
            if (where != null) add(stringResource(R.string.port_fact_destination) to where)
        }
        if (ui.installed) {
            val here = ui.version ?: stringResource(R.string.port_state_installed)
            val newer = availableVersion(ui.update.appTag, ui.version)
            add(stringResource(R.string.port_fact_version) to if (newer == null) here else here + " · " + stringResource(app.gameport.core.designsystem.R.string.port_version_available, newer))
        }
    }
    InfoStrip(facts)
}

private const val NO_SIZE = "—"
