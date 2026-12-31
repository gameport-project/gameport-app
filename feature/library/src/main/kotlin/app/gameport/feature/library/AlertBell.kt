package app.gameport.feature.library

import androidx.compose.runtime.saveable.rememberSaveable
import app.gameport.core.designsystem.component.PatchAllDialog
import app.gameport.core.designsystem.shell.ShellWindow
import app.gameport.core.designsystem.shell.rememberWindowArrow
import app.gameport.core.designsystem.component.WindowHeader
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import app.gameport.core.designsystem.component.NotificationBell
import app.gameport.core.designsystem.theme.NotificationOrange
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.GlassIconButton
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.AlertDisplay
import kotlinx.coroutines.delay

/**
 * The bell of the header: the games that got an Android version, and what concerns GamePort and this device (updates, patches, the connection, the room left). A tap opens the list.
 * Nothing when there is nothing of the kind and the player turned the alerts off.
 */
@Composable
fun AlertBell(
    onOpenGame: (Int) -> Unit,
    onOpenStorage: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenSteamSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlertsViewModel = hiltViewModel(),
    noticesViewModel: NoticesViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val notices by noticesViewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshStorage() }
    // The window of "patch all": opened by the line that starts it, and by the same line while it runs. Closing it stops nothing.
    var patchWindow by rememberSaveable { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val anchor = rememberWindowArrow()
    // The alerts about games can be turned off; a device that is nearly full, an update or a patch is told anyway.
    val shown = ui.display != AlertDisplay.OFF || ui.lowStorageBytes != null || notices.hasNotices
    if (shown) {
        NotificationBell(count = ui.unread + notices.count, onClick = { open = true }, contentDescription = stringResource(R.string.alerts_bell), modifier = modifier.then(anchor.modifier), selected = open)
    }
    ShellWindow(open && shown, onDismiss = { open = false }, arrowFromEnd = anchor.fromEnd) {
        fun leave(to: () -> Unit) { open = false; to() }
        WindowHeader(stringResource(R.string.alerts_title), stringResource(R.string.alerts_close), { open = false })
        BellNotices(
            notices, ui.lowStorageBytes,
            onOpenStorage = { leave(onOpenStorage) },
            onOpenDownloads = { leave(onOpenDownloads) },
            onOpenUpdates = { leave(onOpenUpdates) },
            onOpenSteamSettings = { leave(onOpenSteamSettings) },
            onPatchAll = {
                if (!notices.patchAll.running) noticesViewModel.onPatchAll()
                open = false
                patchWindow = true
            },
        )
        val games = if (ui.display == AlertDisplay.OFF) emptyList() else ui.items
        if (games.isEmpty() && ui.lowStorageBytes == null && !notices.hasNotices) {
            Text(stringResource(R.string.alerts_empty), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp))
        }
        games.forEach { item -> GameAlertRow(item) { viewModel.onRead(item.appId); leave { onOpenGame(item.appId) } } }
        if (ui.unreadGames > 0) {
            PillButton(stringResource(R.string.alerts_read_all), Icons.Filled.DoneAll, onClick = viewModel::onReadAll, modifier = Modifier.fillMaxWidth())
        }
    }
    if (patchWindow) {
        notices.patchAll.progress?.let { progress ->
            PatchAllDialog(
                state = progress,
                names = notices.names,
                onClose = {
                    patchWindow = false
                    if (progress.finished) noticesViewModel.onClosePatchAll()
                },
                onStop = noticesViewModel::onStopPatchAll,
            )
        }
    }
}

/**
 * The card of the home that tells it in words, shown when the player chose "bell and card" and it is not folded: the number of new games, and a button that folds it to the bell.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertCard(onOpenGame: (Int) -> Unit, modifier: Modifier = Modifier, viewModel: AlertsViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    if (!ui.cardShown) return
    val first = ui.items.first { it.unread }
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = pageSide()).glass(Shapes.Card).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val centred = Modifier.align(Alignment.CenterVertically)
        Icon(Icons.Filled.Notifications, contentDescription = null, tint = NotificationOrange, modifier = centred.size(26.dp))
        Text(
            if (ui.unreadGames == 1) stringResource(R.string.alerts_card_one, first.name) else pluralStringResource(R.plurals.alerts_card_many, ui.unreadGames, ui.unreadGames),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            // A narrow window puts the buttons under the words.
            modifier = centred.weight(1f).widthIn(min = 200.dp),
        )
        if (ui.unreadGames == 1) {
            PillButton(stringResource(R.string.alerts_view), Icons.AutoMirrored.Filled.OpenInNew, onClick = { viewModel.onRead(first.appId); onOpenGame(first.appId) }, modifier = centred)
        }
        CircleButton(Icons.Filled.Close, stringResource(R.string.alerts_fold), onClick = { viewModel.onFold(true) }, modifier = centred)
    }
}

/** The card is there when the player chose "bell and card", has not folded it, and something is new. */
internal val AlertsUi.cardShown: Boolean get() = display == AlertDisplay.BELL_AND_CARD && !folded && unreadGames > 0
