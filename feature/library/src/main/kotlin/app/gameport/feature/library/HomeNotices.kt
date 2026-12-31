package app.gameport.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ConnectionNotice
import app.gameport.core.designsystem.component.NoticeTone
import app.gameport.core.designsystem.component.StatusNotice
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.model.SteamConnection

private val LibraryUiState.Content.patchAllVisible: Boolean get() = patchAll.behind > 0 || patchAll.running

/** Whether the home has a notice to show about Steam, updates or patches. */
internal val LibraryUiState.Content.hasNotices: Boolean
    get() = appUpdate != null || updates.isNotEmpty() || connection != SteamConnection.ONLINE || patchAllVisible

/** What the home tells above its rows: how GamePort stands with Steam, what can be updated or patched, and the reading of the account. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeNotices(state: LibraryUiState.Content, nav: LibraryNav, showTabs: Boolean, onTabSelected: (LibraryTab) -> Unit, onPatchAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = pageSide()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTabs) KindTabs(state.tab, onTabSelected, Modifier.tourTarget(TourIds.HOME_TABS))
        if (state.isScanning) ScanStatus(state.scanProgress)
        if (state.hasNotices) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectionNotice(state.connection, onClick = nav.onOpenSteamSettings)
                state.appUpdate?.let { StatusNotice(stringResource(R.string.library_app_update, it), icon = Icons.Rounded.Download, onClick = nav.onOpenUpdates, tone = NoticeTone.UPDATE) }
                // Installed games with a newer build, in green; a name too long for the notice is cut.
                if (state.updates.isNotEmpty()) {
                    StatusNotice(
                        label = if (state.updates.size == 1) stringResource(R.string.library_game_update_one, state.updates.first())
                        else stringResource(R.string.library_game_update_many, state.updates.size),
                        icon = Icons.Rounded.Download,
                        onClick = nav.onOpenDownloads,
                        tone = NoticeTone.UPDATE,
                    )
                }
                // Games patched by an older GamePort: one press patches them all, and the notice shows how far it is.
                if (state.patchAllVisible) {
                    val progress = state.patchAll.progress
                    StatusNotice(
                        label = if (state.patchAll.running && progress != null) stringResource(R.string.library_patch_all_running, (progress.done + 1).coerceAtMost(progress.total), progress.total)
                        else stringResource(R.string.library_patch_all, state.patchAll.behind),
                        icon = Icons.Filled.Build,
                        onClick = onPatchAll,
                        tone = NoticeTone.ATTENTION,
                    )
                }
            }
        }
    }
}
