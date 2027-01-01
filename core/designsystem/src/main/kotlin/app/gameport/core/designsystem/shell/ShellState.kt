package app.gameport.core.designsystem.shell

import dev.chrisbanes.haze.HazeState
import androidx.compose.runtime.mutableIntStateOf
import app.gameport.core.designsystem.theme.Dimens
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.remember
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.gameport.core.model.Art
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What the pages on screen ask of the header. Each entry is there while the page that made it is composed; the latest one wins, which during a change of page is the page coming in.
 */
class ShellState {
    internal val actions = mutableStateListOf<State<@Composable RowScope.() -> Unit>>()
    internal val downloads = mutableStateListOf<State<Int>>()
    internal val backs = mutableStateListOf<State<() -> Unit>>()
    internal val shoulders = mutableStateListOf<State<Pair<() -> Unit, () -> Unit>>>()
    internal val scrims = mutableStateListOf<State<() -> Unit>>()
    internal val arts = mutableStateListOf<State<Art?>>()
    internal val helps = mutableStateListOf<State<app.gameport.core.model.TourKind>>()
    internal val leads = mutableStateListOf<State<@Composable RowScope.() -> Unit>>()
    internal val windows = mutableStateListOf<State<ShellWindowEntry>>()

    /** How many lists are open against their button: the page is recorded for their blur meanwhile. */
    internal var openMenus by mutableIntStateOf(0)

    /** What the windows over the page blur. */
    internal val pageHaze = HazeState()

    /** The picture last asked for behind the pages: a page that names none keeps it. */
    internal var art by mutableStateOf<Art?>(null)
}

/** The blur of the page, for what opens over it in a window of its own, such as a list. */
internal val LocalPageHaze = staticCompositionLocalOf<HazeState?> { null }

/** For as long as a list is open: the page is recorded, and the list is told what to blur. Null where there is nothing to blur. */
@Composable
internal fun pageBlurForMenu(): HazeState? {
    val shell = LocalShellState.current
    DisposableEffect(shell) {
        shell?.let { it.openMenus++ }
        onDispose { shell?.let { it.openMenus-- } }
    }
    return LocalPageHaze.current
}

/** Null where there is no shell (sign-in, guest, previews): the effects then do nothing. */
val LocalShellState = staticCompositionLocalOf<ShellState?> { null }

/**
 * Whether the header of the app is drawn around the page. The shell is there without it too (a guest), and then a page keeps its own back arrow and draws its own picture: what it
 * registers for the header would not be seen.
 */
val LocalShellHeader = compositionLocalOf { false }

@Composable
private fun <T> Register(value: T, list: (ShellState) -> SnapshotStateList<State<T>>) {
    val shell = LocalShellState.current ?: return
    val latest = rememberUpdatedState(value)
    DisposableEffect(shell) {
        list(shell).add(latest)
        onDispose { list(shell).remove(latest) }
    }
}

/**
 * The buttons of this page in the header (its bell, its menu), before the settings. They are composed in the header, not in the page: a ViewModel they need is taken by the page and
 * handed to them, or they would get another one.
 */
@Composable
fun HeaderActions(content: @Composable RowScope.() -> Unit) = Register(content) { it.actions }

/** The help of this page in the header: the question mark stands last, after every other button. */
@Composable
fun HeaderHelp(kind: app.gameport.core.model.TourKind) = Register(kind) { it.helps }

/** The help of a page: at the far right of the header where there is one, else where the page puts it. */
@Composable
fun PageHelp(kind: app.gameport.core.model.TourKind) {
    if (LocalShellHeader.current) HeaderHelp(kind) else TourHelpButton(kind)
}

/** The number on the downloads button of the header while this page is shown. */
@Composable
fun HeaderDownloads(count: Int) = Register(count) { it.downloads }

/** A back arrow at the left of the header, in the place of the logo. */
@Composable
fun HeaderBack(onBack: () -> Unit) = Register(onBack) { it.backs }

/** L1 and R1 while the focus is anywhere in the window, the header included. */
@Composable
fun ShellShoulderKeys(onPrevious: () -> Unit, onNext: () -> Unit) = Register(onPrevious to onNext) { it.shoulders }

/** A panel is open over the page: the header is dimmed and a press on it closes the panel, as anywhere else outside it. */
@Composable
fun ShellScrim(open: Boolean, onDismiss: () -> Unit) {
    if (open) Register(onDismiss) { it.scrims }
}

/** What stands before the buttons of the header, such as the tabs of a page. Composed in the header, as [HeaderActions]. */
@Composable
fun HeaderLead(content: @Composable RowScope.() -> Unit) = Register(content) { it.leads }

/** The picture behind the pages, from this one on: the latest page on screen that names one wins. An [Art] with nothing to try asks for the colours alone. */
@Composable
fun ShellArtwork(art: Art?) = Register(art) { it.arts }

/** The colours alone behind a page that is there to be read, such as the settings: no picture left by the page before. */
@Composable
fun PlainBackdrop() = ShellArtwork(Art(""))

internal class ShellWindowEntry(
    val onDismiss: () -> Unit,
    val arrowFromEnd: Dp?,
    val modal: Boolean,
    val width: Dp,
    val header: (@Composable () -> Unit)?,
    val footer: (@Composable () -> Unit)?,
    val content: @Composable ColumnScope.() -> Unit,
)

/**
 * A window over the whole page, hung under the header at the right (a sheet on a phone), over a light scrim; the page behind shows through it, blurred. [content] is composed in
 * the shell: a ViewModel it needs is taken by the caller and handed to it. [arrowFromEnd] puts an arrow on its top edge, that far from the right edge of the window of the app.
 * A window that is not [modal] leaves the page usable beside it: no scrim, and the focus stays where it is.
 * [header] and [footer] stay in view; only [content] scrolls between them when the window is too short.
 */
@Composable
fun ShellWindow(
    open: Boolean,
    onDismiss: () -> Unit,
    arrowFromEnd: Dp? = null,
    modal: Boolean = true,
    width: Dp = Dimens.PanelWidth,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (open) {
        BackHandler(enabled = modal, onBack = onDismiss)
        Register(ShellWindowEntry(onDismiss, arrowFromEnd, modal, width, header, footer, content)) { it.windows }
    }
}

/** Where a button of the header stands, for the arrow of its window: put [modifier] on the button and give [fromEnd] to [ShellWindow]. */
class WindowArrow internal constructor(val modifier: Modifier, val fromEnd: Dp?)

@Composable
fun rememberWindowArrow(): WindowArrow {
    var fromEnd by remember { mutableStateOf<Dp?>(null) }
    val density = LocalDensity.current
    val view = LocalView.current
    val modifier = Modifier.onGloballyPositioned { at ->
        fromEnd = with(density) { (view.rootView.width - at.positionInRoot().x - at.size.width / 2f).toDp() }
    }
    return WindowArrow(modifier, fromEnd)
}
