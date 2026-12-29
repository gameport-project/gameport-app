package app.gameport.whatsnew

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.feature.ports.PortsNewsDialog
import app.gameport.feature.ports.PortsNewsViewModel
import kotlinx.coroutines.delay

/** What the window about the ports waits for. */
internal data class HomeMoment(
    /** The home is the page on screen, with its games: it is not reading the library for the first time. */
    val homeReady: Boolean,
    /** A guided tour is on screen, or the first one is about to start. */
    val tour: Boolean,
    /** It was found out whether there is news of this version, and there is none left to show. */
    val newsOver: Boolean,
    /** A game or a port is being installed: Android's own question can come at any time. */
    val installing: Boolean,
    /** The window of the home is the one in use: false under any dialog, menu, permission or question of the system, and while GamePort is behind. */
    val focused: Boolean,
) {
    val quiet: Boolean get() = homeReady && !tour && newsOver && !installing && focused
}

/** The window that tells of the ports, once, when the home has been [HomeMoment.quiet] for a moment. */
@Composable
internal fun PortsNewsHost(moment: HomeMoment, ports: PortsNewsViewModel, onOpenPorts: () -> Unit) {
    val due by ports.due.collectAsStateWithLifecycle()
    val open by ports.open.collectAsStateWithLifecycle()
    val news by ports.news.collectAsStateWithLifecycle()
    val quiet = due && moment.quiet
    LaunchedEffect(quiet) {
        if (!quiet) return@LaunchedEffect
        delay(QUIET_MS)
        ports.onQuiet()
    }
    val shown = news
    if (open && shown != null) PortsNewsDialog(shown, onOpenPorts = { ports.onClose(); onOpenPorts() }, onClose = ports::onClose)
}

/** Whether this window of the app is the one in use. */
@Composable
internal fun windowInUse(): Boolean = LocalWindowInfo.current.isWindowFocused

@Composable
internal fun newsOver(news: WhatsNewViewModel = hiltViewModel()): Boolean = news.over.collectAsStateWithLifecycle().value

private const val QUIET_MS = 1_500L
