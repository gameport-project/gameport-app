package app.gameport.core.designsystem.component

import androidx.compose.ui.graphics.Shape
import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import app.gameport.core.designsystem.theme.windowVeil
import app.gameport.core.designsystem.theme.LocalBackdropArtwork
import app.gameport.core.designsystem.theme.LocalBackdropColors
import app.gameport.core.designsystem.shell.LocalShellState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * A dialog on the background the player chose for the app (the gradient behind the pages), instead of the stock
 * Material surface. Every dialog in GamePort uses this one.
 */
@Composable
fun BackdropDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    minWidth: Dp = WindowWidth,
    maxWidth: Dp = WindowWidth,
    padding: Dp = WindowPadding,
    maxTextHeight: Dp = 480.dp,
    maxHeight: Dp = Dp.Unspecified,
    /** Shown between the text and the buttons, always in view: it does not scroll with the text. */
    pinned: (@Composable () -> Unit)? = null,
    /** Lets [maxWidth] go past the 560 dp the system's dialogs stop at, for a window its pictures carry; a margin is kept on a small screen. */
    wide: Boolean = false,
) {
    // The windows of the app keep their width where the system's dialogs would be narrower (a short screen).
    DialogFrame(onDismissRequest, modifier, wide || minWidth >= WindowWidth) {
        // A window of its own: nothing of the page under it can be blurred from here.
        androidx.compose.runtime.CompositionLocalProvider(
            app.gameport.core.designsystem.theme.LocalWindowHaze provides null,
        ) {
        WindowSurface {
            Column(
                Modifier
                    .widthIn(min = minWidth, max = maxWidth)
                    .then(if (maxHeight != Dp.Unspecified) Modifier.heightIn(max = maxHeight) else Modifier)
                    .padding(padding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                title?.let { ProvideTextStyle(MaterialTheme.typography.headlineSmall) { it() } }
                text?.let {
                    // With a maximum height for the whole dialog, the text takes what the title and the buttons leave and scrolls; without one, it has its own maximum.
                    val room = if (maxHeight != Dp.Unspecified) Modifier.weight(1f, fill = false) else Modifier.heightIn(max = maxTextHeight)
                    Column(room.verticalScroll(rememberScrollState())) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium) { it() }
                    }
                }
                pinned?.invoke()
                if (confirmButton != null || dismissButton != null) {
                    // The way out first, the action last, each taking its share of the width.
                    SharedDialogButtons(listOfNotNull(dismissButton, confirmButton).map { button -> { share: Modifier -> Box(share, propagateMinConstraints = true) { button() } } })
                }
            }
        }
        }
    }
}

/**
 * What every window over a page is made of: the blurred picture of the page, or the colours of the player without one, under the veil of the glass.
 * Also for what is drawn over a page without being a dialog, such as the card of the tour.
 */
@Composable
internal fun WindowSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = Shapes.Window
    Surface(modifier, shape = shape, color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { WindowGround(shape, content = content) }
}

/** The ground of a window of any [shape]. */
@Composable
internal fun WindowGround(shape: Shape, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val art = if (LocalBackdropArtwork.current.shown) LocalShellState.current?.art?.takeIf { it.candidates.isNotEmpty() } else null
    val colors = LocalBackdropColors.current
    Box(modifier.clip(shape)) {
        if (art != null) AppBackdrop(art, Modifier.matchParentSize())
        Box(Modifier.then(if (art == null) Modifier.background(Brush.linearGradient(colors.toList())) else Modifier).windowVeil(shape)) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogFrame(onDismissRequest: () -> Unit, modifier: Modifier, wide: Boolean, content: @Composable () -> Unit) {
    if (wide) {
        Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) { Box(modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { content() } }
    } else {
        BasicAlertDialog(onDismissRequest = onDismissRequest, modifier = modifier) { content() }
    }
}
