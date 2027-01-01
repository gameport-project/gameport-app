package app.gameport.core.designsystem.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/** A page that takes the focus when it opens, so a direction of the gamepad goes into it. */
@Composable
fun GamepadPage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    // While the page itself holds the focus, a direction of the gamepad goes into it: without this nothing on the page could be reached, and no ring was ever shown.
    val focus = LocalFocusManager.current
    var onPageItself by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .onFocusChanged { onPageItself = it.isFocused }
            .onKeyEvent { event -> onPageItself && event.type == KeyEventType.KeyDown && event.key in DIRECTIONS && focus.moveFocus(FocusDirection.Enter) }
            .focusTarget(),
        content = content,
    )
}

private val DIRECTIONS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
