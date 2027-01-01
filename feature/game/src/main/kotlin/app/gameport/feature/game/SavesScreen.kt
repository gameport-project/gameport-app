package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import app.gameport.core.designsystem.component.ButtonKind
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.SaveFileState
import app.gameport.core.model.SaveOverview

private enum class Confirming { RESTORE, SEND, USE_PC, LINK_PC, RESTORE_PC, CLEAR_LOCAL }

/** What a confirmation asks and does. */
private class DialogSpec(val title: Int, val message: Int, val confirm: Int, val icon: ImageVector, val onConfirm: () -> Unit)

/** Where a game's saves stand: this device and Steam Cloud side by side, with the two ways to settle a difference. */
@Composable
fun SavesScreen(onBack: () -> Unit, viewModel: SavesViewModel = hiltViewModel()) {
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val gameName by viewModel.gameName.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    SavesContent(
        overview, gameName, refreshing, offline, onBack, viewModel::refresh, viewModel::onRestore, viewModel::onSend, viewModel::onCancelPending,
        busy = busy,
        failed = failed,
        onUsePcChanged = viewModel::onUsePcChanged,
        onClearLocal = viewModel::onClearLocal,
        cleared = viewModel.cleared.collectAsStateWithLifecycle().value,
        onLinkPc = viewModel::onLinkPc,
        onUnlinkPc = viewModel::onUnlinkPc,
        onRestorePc = viewModel::onRestorePc,
    )
}

/** The page of the saves, from what it shows: the screen feeds it from the game, the tour of the page feeds it made-up values. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavesContent(
    overview: SaveOverview,
    gameName: String,
    refreshing: Boolean,
    offline: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRestore: () -> Unit,
    onSend: () -> Unit,
    onCancelPending: () -> Unit,
    busy: PcBusy? = null,
    failed: PcBusy? = null,
    onUsePcChanged: (Boolean) -> Unit = {},
    onClearLocal: () -> Unit = {},
    cleared: Int? = null,
    onLinkPc: () -> Unit = {},
    onUnlinkPc: () -> Unit = {},
    onRestorePc: () -> Unit = {},
) {
    var confirming by remember { mutableStateOf<Confirming?>(null) }
    // The Android saves are shown unless the player asks to see the Windows ones.
    var showPc by remember { mutableStateOf(false) }
    // The options for the Windows saves are folded: a block of switches is not what most players need on this page.
    var advanced by remember { mutableStateOf(false) }
    val pc = overview.pc
    val viewingPc = showPc && pc != null
    val shownFiles = if (viewingPc) pc!!.files else overview.files

    confirming?.let { action ->
        val spec = when (action) {
            Confirming.RESTORE -> DialogSpec(R.string.saves_restore_title, R.string.saves_restore_message, R.string.saves_restore_confirm, Icons.Filled.CloudDownload, onRestore)
            Confirming.SEND -> DialogSpec(R.string.saves_send_title, R.string.saves_send_message, R.string.saves_send_confirm, Icons.Filled.CloudUpload, onSend)
            Confirming.USE_PC -> DialogSpec(R.string.saves_pc_use_title, R.string.saves_pc_use_message, R.string.saves_pc_use_confirm, Icons.Filled.Check) { onUsePcChanged(true) }
            Confirming.LINK_PC -> DialogSpec(R.string.saves_pc_link_title, R.string.saves_pc_link_message, R.string.saves_pc_link_confirm, Icons.Filled.Link, onLinkPc)
            Confirming.RESTORE_PC -> DialogSpec(R.string.saves_pc_restore_title, R.string.saves_pc_restore_message, R.string.saves_pc_restore_confirm, Icons.Filled.Restore, onRestorePc)
            Confirming.CLEAR_LOCAL -> DialogSpec(R.string.saves_clear_title, R.string.saves_clear_message, R.string.saves_clear_confirm, Icons.Filled.Delete, onClearLocal)
        }
        ConfirmDialog(
            title = stringResource(spec.title),
            text = stringResource(spec.message),
            confirmLabel = stringResource(spec.confirm),
            confirmIcon = spec.icon,
            dismissLabel = stringResource(R.string.game_settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = {
                confirming = null
                spec.onConfirm()
            },
            onDismiss = { confirming = null },
            danger = true,
        )
    }

    val compact = windowSize().compact
    SubPage(
        stringResource(R.string.saves_title),
        gameName,
        onBack,
        mark = { MarkTile(Icons.Outlined.Save) },
        tour = app.gameport.core.model.TourKind.GAME_SAVES,
        action = {
            if (refreshing) CircularProgressIndicator(Modifier.size(24.dp))
            val anchor = Modifier.tourTarget(TourIds.SAVES_REFRESH)
            if (compact) CircleButton(Icons.Filled.Refresh, stringResource(R.string.saves_refresh), onRefresh, anchor, enabled = !refreshing)
            else PillButton(stringResource(R.string.saves_refresh), Icons.Filled.Refresh, onRefresh, anchor, enabled = !refreshing)
        },
    ) {
            val list = rememberLazyListState()
            // The advanced options stand before the files: opening them brings them into view.
            LaunchedEffect(advanced) { if (advanced) list.animateScrollToItem(1) }
            // The buttons follow the files, and stay in view when the files are many.
            LazyColumn(Modifier.weight(1f, fill = false).tourTarget(TourIds.SAVES_FILES), list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "summary") {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        Summary(
                            if (viewingPc) pc!!.files.isNotEmpty() && pc.files.all { it.identical } else overview.inSync,
                            shownFiles.isEmpty(),
                            overview.localSeenMillis,
                            overview.cloudSeenMillis,
                            offline,
                        )
                    }
                }
                if (pc != null) {
                    item(key = "windows") {
                        if (advanced) PcCard(
                            pc, viewingPc, busy, failed,
                            onShowChanged = { showPc = it },
                            onUseChanged = { on -> if (on) confirming = Confirming.USE_PC else onUsePcChanged(false) },
                            onLinkChanged = { on -> if (on) confirming = Confirming.LINK_PC else onUnlinkPc() },
                            onRestore = { confirming = Confirming.RESTORE_PC },
                            cleared = cleared,
                            onClear = { confirming = Confirming.CLEAR_LOCAL },
                        ) else PcNotice(pc)
                    }
                }
                overview.pending?.let { direction -> item(key = "pending") { PendingCard(direction, onCancel = onCancelPending) } }
                items(shownFiles, key = SaveFileState::path) { FileCard(it, cloudLabel = if (viewingPc) R.string.saves_pc_side else R.string.saves_side_cloud) }
            }

        FlowRow(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = Dimens.PageBottom).tourTarget(TourIds.SAVES_ACTIONS),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillButton(stringResource(R.string.saves_restore), Icons.Filled.CloudDownload, { confirming = Confirming.RESTORE }, enabled = overview.hasCloud && overview.pending == null, height = 36.dp)
            PillButton(stringResource(R.string.saves_send), Icons.Filled.CloudUpload, { confirming = Confirming.SEND }, enabled = overview.hasLocal && overview.pending == null, height = 36.dp)
            if (pc != null) {
                PillButton(
                    stringResource(R.string.saves_advanced),
                    Icons.Filled.Tune,
                    {
                        advanced = !advanced
                        // Closing the options while the Windows saves are listed would leave no way back to the Android ones.
                        if (!advanced) showPc = false
                    },
                    kind = if (advanced) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                    height = 36.dp,
                )
            }
        }
    }
}
