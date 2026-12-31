package app.gameport.feature.downloads

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.component.PageHeader
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.pageSide
import app.gameport.core.model.InstallState
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.TourKind

@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onGameClick: (Int) -> Unit,
    onPortClick: (String, String?) -> Unit = { _, _ -> },
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val ports by viewModel.ports.collectAsStateWithLifecycle()
    val speedUnit by viewModel.speedUnit.collectAsStateWithLifecycle()
    val updatable by viewModel.updatable.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    DownloadsContent(
        storage = storage,
        entries = entries,
        speedUnit = speedUnit,
        updatable = updatable,
        onBack = onBack,
        onGameClick = onGameClick,
        onUpdate = viewModel::onUpdate,
        onCancel = viewModel::onCancel,
        onPause = viewModel::onPause,
        onReopenConfirmation = viewModel::onReopenConfirmation,
        onDiscard = viewModel::onDiscard,
        onUninstall = viewModel::onUninstall,
        onResume = viewModel::onResume,
        onPlay = { entry -> viewModel.launchIntent(entry)?.let(context::startActivity) },
        ports = ports,
        onPortClick = onPortClick,
        onCancelPort = viewModel::onCancelPort,
        onDismissPort = viewModel::onDismissPort,
        onRetryPort = viewModel::onRetryPort,
        onReopenPortConfirmation = viewModel::onReopenPortConfirmation,
        onPlayPort = { port -> viewModel.launchIntent(port)?.let { runCatching { context.startActivity(it) } } },
        onUninstallPort = viewModel::onUninstallPort,
    )
}

/** The page of the downloads, from what it shows: the screen feeds it from the installs, the tour of the page feeds it made-up entries. */
@Composable
internal fun DownloadsContent(
    entries: List<DownloadEntry>,
    speedUnit: SpeedUnit,
    updatable: Set<Int>,
    onBack: () -> Unit,
    onGameClick: (Int) -> Unit,
    onUpdate: (DownloadEntry) -> Unit,
    onCancel: (Int) -> Unit,
    onPause: (Int) -> Unit,
    onReopenConfirmation: (DownloadEntry) -> Unit = {},
    onDiscard: (Int) -> Unit,
    onUninstall: (Int) -> Unit,
    onResume: (DownloadEntry) -> Unit,
    onPlay: (DownloadEntry) -> Unit,
    ports: List<PortDownload> = emptyList(),
    onPortClick: (String, String?) -> Unit = { _, _ -> },
    onCancelPort: (String) -> Unit = {},
    onDismissPort: (String) -> Unit = {},
    onRetryPort: (String) -> Unit = {},
    onReopenPortConfirmation: () -> Unit = {},
    onPlayPort: (PortDownload) -> Unit = {},
    onUninstallPort: (PortDownload) -> Unit = {},
    notice: (@Composable () -> Unit)? = null,
    storage: Storage? = null,
) {
    // What waits for an update: the button at the top is only for several, one game has its own line and button below.
    val waiting = entries.filter { it.appId in updatable && it.state is InstallState.Installed && it.game != null }
    // The list is ordered by what needs doing first, and the order changes when a game is done (it moves down), once Steam has answered about
    // updates, and so on. A list that keeps its place on the item it showed follows that item down and leaves the rest of the downloads above the top,
    // as if they had gone. The page stays at the top: whatever changes the order, it is put back there.
    val listState = rememberLazyListState()
    val order = entries.map { it.appId }
    LaunchedEffect(order, waiting.size > 1) { listState.scrollToItem(0) }
    val context = LocalContext.current
    val size: (Long) -> String = { Formatter.formatShortFileSize(context, it) }
    Scaffold { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = pageSide(maxWidth)
            Column(Modifier.fillMaxSize().padding(start = side, end = side, top = Dimens.PageTop), verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                PageHeader(
                    title = stringResource(R.string.downloads_title),
                    onBack = onBack,
                    modifier = Modifier.tourTarget(TourIds.DOWNLOADS_HEADER),
                    subtitle = listOfNotNull(
                        storage?.let { stringResource(R.string.downloads_free, size(it.freeBytes)) },
                        if (waiting.size > 1) stringResource(R.string.downloads_update_many, waiting.size) else null,
                    ).joinToString(" · ").ifEmpty { null },
                    tour = TourKind.DOWNLOADS,
                    action = if (waiting.size > 1) {
                        {
                            PillButton(
                                stringResource(R.string.downloads_update_all), Icons.Filled.Download, { waiting.forEach(onUpdate) },
                                Modifier.tourTarget(TourIds.DOWNLOADS_UPDATES), ButtonKind.PRIMARY,
                            )
                        }
                    } else null,
                    mark = { MarkTile(Icons.Filled.Download) },
                )
                notice?.invoke()
                storage?.let { StorageLine(it, size) }
                if (entries.isEmpty() && ports.isEmpty()) EmptyState(stringResource(R.string.downloads_empty), icon = Icons.Filled.Download)
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = Dimens.PageBottom), verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) {
                    // What is being installed comes before the games; what is installed stays after them, as the games do.
                    items(ports.filter { it.state != null }, key = { it.key }) { port ->
                        PortWorkRow(
                            port, speedUnit, onOpen = { onPortClick(port.manifest.id, port.game?.sourceId) },
                            onCancel = { onCancelPort(port.manifest.id) }, onDismiss = { onDismissPort(port.manifest.id) },
                            onRetry = { onRetryPort(port.manifest.id) }, onReopenConfirmation = onReopenPortConfirmation,
                        )
                    }
                    items(entries, key = DownloadEntry::appId) { entry ->
                        EntryCard(
                            modifier = if (entry.appId == entries.first().appId) Modifier.tourTarget(TourIds.DOWNLOADS_ENTRY) else Modifier,
                            entry = entry,
                            speedUnit = speedUnit,
                            updateAvailable = entry.appId in updatable,
                            size = storage?.games?.get(entry.appId)?.let(size),
                            onUpdate = { onUpdate(entry) },
                            onOpen = { onGameClick(entry.appId) },
                            onCancel = { onCancel(entry.appId) },
                            onPause = { onPause(entry.appId) },
                            onReopenConfirmation = { onReopenConfirmation(entry) },
                            onDiscard = { onDiscard(entry.appId) },
                            onUninstall = { onUninstall(entry.appId) },
                            onResume = { onResume(entry) },
                            onPlay = { onPlay(entry) },
                        )
                    }
                    items(ports.filter { it.state == null }, key = { it.key }) { port ->
                        PortRow(
                            port, onOpen = { onPortClick(port.manifest.id, port.game?.sourceId) },
                            onPlay = { onPlayPort(port) },
                            onUninstall = { onUninstallPort(port) },
                        )
                    }
                }
            }
        }
    }
}
