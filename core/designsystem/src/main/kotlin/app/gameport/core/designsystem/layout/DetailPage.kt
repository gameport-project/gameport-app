package app.gameport.core.designsystem.layout

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import app.gameport.core.designsystem.component.AppBackdrop
import app.gameport.core.designsystem.shell.LocalShellState
import app.gameport.core.designsystem.shell.ShellArtwork
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.Art

/**
 * The skeleton of the page of a game and of the page of a port: the pictures ([cover]), beside them the title, pills and facts, with the [strip] aligned with their bottom; then a
 * full width [banner] (an install going on), then the main [action] beside the messages of the page, then the sections. On a narrow window everything is one column, in that order.
 * A null [action] leaves the messages the whole width. [picturesWidth] is the width of [cover] when it holds more than the cover itself.
 * The tools of the page go in the header, not here; [top] is what stands above the cover.
 *
 * In a short wide window (a phone on its side) the main action goes under the title, so it is in view without scrolling. [headingInset] is the room a card laid over the page
 * takes at the right: the title stays clear of it.
 *
 * The [artwork] is the picture behind the whole page, blurred like the one of every other page. An [artworkPercent] of 0 (the player's choice) leaves the colours alone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailPage(
    title: String,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    artwork: Art? = null,
    artworkPercent: Int = 0,
    top: @Composable () -> Unit = {},
    pills: @Composable () -> Unit = {},
    facts: @Composable ColumnScope.() -> Unit = {},
    banner: @Composable () -> Unit = {},
    action: (@Composable () -> Unit)? = null,
    /** More commands beside the main action, as tall as it. */
    beside: (@Composable () -> Unit)? = null,
    strip: (@Composable () -> Unit)? = null,
    picturesWidth: Dp? = null,
    headingInset: Dp = 0.dp,
    notices: @Composable () -> Unit = {},
    sections: @Composable ColumnScope.() -> Unit = {},
) {
    val window = windowSize()
    val coverWidth = window.detailCoverWidth
    val pictures = picturesWidth ?: coverWidth
    val picture = artwork?.let { if (artworkPercent > 0) it else Art("") }
    // Without the app's header (a guest) there is no shell to draw it: the page draws it behind itself.
    val shell = LocalShellState.current
    if (shell != null) ShellArtwork(picture)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = maxWidth < Dimens.CompactWidth
        val side = if (compact) Dimens.PageSideCompact else Dimens.PageSide
        if (shell == null) AppBackdrop(picture)
        val short = !compact && window.height < SHORT_WINDOW
        val clear = if (compact) Modifier else Modifier.padding(end = headingInset)
        val roomy = maxWidth >= ROOMY_WIDTH && headingInset == 0.dp
        val titleStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Normal).let {
            when {
                roomy -> it.copy(fontSize = 36.sp, lineHeight = 42.sp)
                headingInset > 0.dp -> it.copy(fontSize = 24.sp, lineHeight = 30.sp)
                else -> it.copy(fontSize = 28.sp, lineHeight = 34.sp)
            }
        }
        val heading: @Composable ColumnScope.() -> Unit = {
            Text(title, clear, style = titleStyle)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { pills() }
            if (short && action != null) Box(Modifier.widthIn(max = Dimens.MainActionWidth)) { action() }
            facts()
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(start = side, end = side, top = if (compact) Dimens.PageTop else Dimens.DetailTop, bottom = Dimens.DetailTop),
            verticalArrangement = Arrangement.spacedBy(if (compact) Dimens.BlockGap else Dimens.DetailGap),
        ) {
            top()
            if (compact) {
                Box(Modifier.fillMaxWidth(), Alignment.Center) { Box(Modifier.width(pictures)) { cover() } }
                heading()
                strip?.invoke()
                banner()
                action?.invoke()
                beside?.invoke()
                notices()
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Box(Modifier.width(pictures)) { cover() }
                    // As tall as the cover at least, so the strip ends where the pictures end.
                    Column(Modifier.weight(1f).heightIn(min = coverWidth * 1.5f), verticalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = heading)
                        strip?.let { Box(Modifier.padding(top = 8.dp)) { it() } }
                    }
                }
                banner()
                if (action == null || short) {
                    if (action != null) beside?.invoke()
                    notices()
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap), verticalAlignment = Alignment.Top) {
                        Box(Modifier.width(Dimens.MainActionWidth)) { action() }
                        beside?.invoke()
                        Box(Modifier.weight(1f)) { notices() }
                    }
                }
            }
            sections()
        }
    }
}

/** From this width the title of the page is large. */
private val ROOMY_WIDTH = 1000.dp

/** Under this height a wide window has no room for the main action below the cover. */
private val SHORT_WINDOW = 420.dp
