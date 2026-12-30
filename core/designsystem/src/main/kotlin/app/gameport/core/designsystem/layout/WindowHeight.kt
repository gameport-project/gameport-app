package app.gameport.core.designsystem.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The height in pixels of the window of the app, set once at its root: a dialog window is smaller than the app's (it leaves out the bars). */
val LocalAppWindowHeightPx = androidx.compose.runtime.compositionLocalOf { 0 }

/** Gives everything inside the height of the app's window, which [dialogMaxHeight] reads. */
@Composable
fun ProvideAppWindowHeight(content: @Composable () -> Unit) {
    // The root view of the window, which is what is on screen; the window info and the configuration both leave out part of it.
    val view = androidx.compose.ui.platform.LocalView.current
    var height by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(view.rootView.height) }
    androidx.compose.runtime.DisposableEffect(view) {
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> height = view.rootView.height }
        view.rootView.addOnLayoutChangeListener(listener)
        // Read now too: the window may already have been laid out, and then no change is ever reported.
        height = view.rootView.height
        onDispose { view.rootView.removeOnLayoutChangeListener(listener) }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalAppWindowHeightPx provides height, content = content)
}

/**
 * The most height a dialog may take: about [fraction] (70 % by default) of the window of the app, whatever its size. What does not fit
 * scrolls. For dialogs whose content can be long.
 */
@Composable
fun dialogMaxHeight(fraction: Float = 0.7f): Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val windowHeight = LocalAppWindowHeightPx.current
    // The dialog window keeps about 56 dp of margin around the card, which counts in the height it is given: it is added so the card itself has the fraction asked.
    val margin = 56.dp
    if (windowHeight <= 0) return (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * fraction).dp + margin
    return with(density) { (windowHeight * fraction).toDp() } + margin
}
