package app.gameport.feature.library

import app.gameport.core.designsystem.component.BellCard
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import app.gameport.core.designsystem.component.BellLine
import app.gameport.core.designsystem.component.NotificationBell
import app.gameport.core.designsystem.theme.NotificationOrange
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntOffset
import android.text.format.Formatter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.min
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.AlertDisplay
import kotlinx.coroutines.delay

/**
 * The bell next to the Discord button: white when there is nothing new, orange with a small shake and the number of the new ones when there is. A tap opens the list. Nothing when the player turned
 * the alerts off.
 */
@Composable
fun AlertBell(onOpenGame: (Int) -> Unit, onOpenStorage: () -> Unit, modifier: Modifier = Modifier, viewModel: AlertsViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshStorage() }
    // The alerts about games can be turned off; a device that is nearly full is told anyway, it is not about a game.
    if (ui.display == AlertDisplay.OFF && ui.lowStorageBytes == null) return
    var open by remember { mutableStateOf(false) }
    val unread = ui.unread
    Box(modifier) {
        NotificationBell(count = unread, onClick = { open = true }, contentDescription = stringResource(R.string.alerts_bell), size = if (isCompactWindow()) Dimens.HeaderButtonCompact else BELL_SIZE)
        if (open) AlertsCard(ui, onClose = { open = false }, onOpenStorage = { open = false; onOpenStorage() }, onOpenGame = { id -> viewModel.onRead(id); open = false; onOpenGame(id) }, onRead = viewModel::onRead, onReadAll = viewModel::onReadAll)
    }
}

/** The card under the bell, the same one as the game page's: a line for each game, tapping it opens the game; a button marks them all as read. */
@Composable
private fun AlertsCard(ui: AlertsUi, onClose: () -> Unit, onOpenStorage: () -> Unit, onOpenGame: (Int) -> Unit, onRead: (Int) -> Unit, onReadAll: () -> Unit) {
    // The bell stands at the right of the header: the card hangs towards the left, held inside the window, its arrow on the middle of the bell, whatever its size.
    val minArrow = with(LocalDensity.current) { ARROW_FROM_EDGE.toPx() }
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
    var arrow by remember { mutableStateOf(minArrow) }
    val position = remember(minArrow, gap, margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val bell = anchorBounds.center.x
                val furthest = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
                val x = (bell + minArrow.toInt() - popupContentSize.width).coerceIn(margin, furthest)
                arrow = (x + popupContentSize.width - bell).toFloat().coerceAtLeast(minArrow)
                return IntOffset(x, anchorBounds.bottom + gap)
            }
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        BellCard(
            title = stringResource(R.string.alerts_title),
            closeLabel = stringResource(R.string.alerts_close),
            arrowOffsetPx = arrow,
            onClose = onClose,
            minWidth = 300.dp,
            maxWidth = min(420.dp, LocalConfiguration.current.screenWidthDp.dp - 16.dp),
            maxHeight = dialogMaxHeight(),
        ) {
            val games = if (ui.display == AlertDisplay.OFF) emptyList() else ui.items
            ui.lowStorageBytes?.let { free ->
                BellLine(
                    text = stringResource(R.string.alerts_low_storage, Formatter.formatFileSize(LocalContext.current, free)),
                    new = true,
                    onClick = onOpenStorage,
                    readLabel = stringResource(R.string.alerts_read_all),
                    onRead = null,
                )
            }
            if (games.isEmpty() && ui.lowStorageBytes == null) {
                Text(stringResource(R.string.alerts_empty), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp))
            } else {
                games.forEach { item -> AlertLine(item, onOpenGame, onRead) }
                if (ui.unreadGames > 0) {
                    PillButton(stringResource(R.string.alerts_read_all), Icons.Filled.DoneAll, onClick = onReadAll, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** One line of the card: the game and why it is told, as the game page's lines are. */
@Composable
private fun AlertLine(item: AlertItem, onOpenGame: (Int) -> Unit, onRead: (Int) -> Unit) {
    val why = listOfNotNull(
        stringResource(R.string.alerts_reason_wishlist).takeIf { item.wishlist },
        stringResource(R.string.alerts_reason_library).takeIf { item.library },
    ).joinToString(" · ")
    BellLine(
        text = stringResource(R.string.alerts_line, item.name, why),
        new = item.unread,
        onClick = { onOpenGame(item.appId) },
        readLabel = stringResource(R.string.alerts_read_all),
        onRead = if (item.unread) ({ onRead(item.appId) }) else null,
    )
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

private val BELL_SIZE = 40.dp
private val ARROW_FROM_EDGE = 32.dp
