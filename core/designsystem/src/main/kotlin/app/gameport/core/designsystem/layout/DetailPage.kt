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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.shell.PageBackdrop
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.Art

/**
 * The skeleton of the page of a game and of the page of a port: cover, title, pills and facts, then a full width [banner] (an install going on), then the main [action] under the
 * cover beside the messages of the page, then the sections. On a narrow window everything is one column, in that order. A null [action] leaves the messages the whole width.
 * The tools of the page go in the header, not here; [top] is what stands above the cover.
 *
 * In a short wide window (a phone on its side) the main action goes under the title, so it is in view without scrolling. [aside] stands beside the cover in a wide window
 * that is not short. [headingInset] is the room a card laid over the page takes at the right: the title, the labels and the action stay clear of it.
 *
 * The [artwork] covers [artworkPercent] percent of the screen's height, fades out at its bottom edge and scrolls with the page. The layout does not depend on it. With
 * [artworkBehindHeader] it fills the window from its very top, header included: only where the app's header is shown (not for a guest), else it starts at the top of the page.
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
    artworkBehindHeader: Boolean = true,
    top: @Composable () -> Unit = {},
    pills: @Composable () -> Unit = {},
    facts: @Composable ColumnScope.() -> Unit = {},
    banner: @Composable () -> Unit = {},
    action: (@Composable () -> Unit)? = null,
    aside: (@Composable () -> Unit)? = null,
    headingInset: Dp = 0.dp,
    notices: @Composable () -> Unit = {},
    sections: @Composable ColumnScope.() -> Unit = {},
) {
    val window = windowSize()
    // The cover and the main action under it are as wide as each other: their edges line up.
    val coverWidth = window.detailCoverWidth
    val artworkHeight = window.height * (artworkPercent.coerceIn(0, 100) / 100f)
    val picture: (@Composable () -> Unit)? = artwork?.takeIf { artworkHeight > 0.dp }?.let { art ->
        { FadingArtwork(art, artworkHeight, Modifier.graphicsLayer { translationY = -scroll.value.toFloat() }) }
    }
    if (picture != null && artworkBehindHeader) PageBackdrop(picture)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = maxWidth < Dimens.CompactWidth
        val side = if (compact) Dimens.PageSideCompact else Dimens.PageSide
        if (picture != null && !artworkBehindHeader) picture()
        val short = !compact && window.height < SHORT_WINDOW
        val clear = if (compact) Modifier else Modifier.padding(end = headingInset)
        val heading: @Composable ColumnScope.() -> Unit = {
            Text(title, clear, style = MaterialTheme.typography.headlineMedium)
            FlowRow(clear, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { pills() }
            if (short && action != null) Box(clear.widthIn(max = ACTION_MAX_WIDTH)) { action() }
            facts()
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = side, vertical = Dimens.PageTop),
            verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
        ) {
            top()
            if (compact) {
                Box(Modifier.fillMaxWidth(), Alignment.Center) { Box(Modifier.width(coverWidth)) { cover() } }
                heading()
                banner()
                action?.invoke()
                notices()
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Box(Modifier.width(coverWidth)) { cover() }
                    if (!short) aside?.invoke()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = heading)
                }
                banner()
                if (action == null || short) {
                    notices()
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap), verticalAlignment = Alignment.Top) {
                        Box(Modifier.width(coverWidth)) { action() }
                        Box(Modifier.weight(1f)) { notices() }
                    }
                }
            }
            sections()
        }
    }
}

/** Under this height a wide window has no room for the main action below the cover. */
private val SHORT_WINDOW = 480.dp
private val ACTION_MAX_WIDTH = 280.dp
