package app.gameport.core.designsystem.shell

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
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
    internal val backdrops = mutableStateListOf<State<@Composable () -> Unit>>()
}

/** Null where there is no shell (sign-in, guest, previews): the effects then do nothing. */
val LocalShellState = staticCompositionLocalOf<ShellState?> { null }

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

/** A picture behind the whole window, the header included: the artwork of the page. */
@Composable
fun PageBackdrop(content: @Composable () -> Unit) = Register(content) { it.backdrops }
