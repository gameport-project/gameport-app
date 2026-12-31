package app.gameport.core.designsystem.shell

import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BubbleArrowHeight
import app.gameport.core.designsystem.component.BubbleShape
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Ink
import app.gameport.core.designsystem.theme.LocalBackdropHaze
import app.gameport.core.designsystem.theme.LocalWindowHaze
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.windowGlass
import dev.chrisbanes.haze.HazeState

/** The window a page asked for with [ShellWindow], over the header and the page. The gamepad stays inside it until it is closed. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ShellWindowHost(state: ShellState, pageHaze: HazeState) {
    val entry = state.windows.lastOrNull()?.value ?: return
    val focus = remember { FocusRequester() }
    // With a gamepad or keys the focus goes into the window; with a pointer it stays put, so no field opens the keyboard by itself.
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    LaunchedEffect(entry.modal, keys) { if (entry.modal && keys) runCatching { focus.requestFocus() } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < Dimens.CompactWidth
        if (entry.modal) Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.25f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = entry.onDismiss)
                .focusProperties { canFocus = false },
        )
        val arrow = entry.arrowFromEnd
        val side = if (compact) Dimens.WindowSideCompact else Dimens.WindowSide
        val shape = if (arrow != null) BubbleShape((arrow - side).coerceAtLeast(0.dp)) else Shapes.Window
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(
                    // The arrow stands above the window: the window itself hangs where the others do.
                    top = (if (compact) Dimens.WindowTopCompact else Dimens.WindowTop) - if (arrow != null) BubbleArrowHeight else 0.dp,
                    start = if (compact) Dimens.WindowSideCompact else 0.dp,
                    end = side,
                    bottom = 12.dp,
                ),
        ) {
            CompositionLocalProvider(
                LocalWindowHaze provides pageHaze,
                LocalBackdropHaze provides null,
                LocalContentColor provides Ink,
                LocalMinimumInteractiveComponentSize provides 0.dp,
            ) {
                Column(
                    Modifier
                        .then(if (compact) Modifier.fillMaxWidth() else Modifier.widthIn(max = entry.width).fillMaxWidth())
                        .focusRequester(focus)
                        .focusProperties { if (entry.modal) onExit = { cancelFocusChange() } }
                        .focusGroup()
                        .onKeyEvent { event ->
                            if (event.key.nativeKeyCode == KeyEvent.KEYCODE_BUTTON_B) entry.onDismiss().let { true } else false
                        }
                        .windowGlass(shape)
                        // A tap on the window must not reach the scrim behind it, which closes it.
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .padding(top = if (arrow != null) BubbleArrowHeight else 0.dp)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    entry.header?.invoke()
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = entry.content,
                    )
                    entry.footer?.invoke()
                }
            }
        }
    }
}
