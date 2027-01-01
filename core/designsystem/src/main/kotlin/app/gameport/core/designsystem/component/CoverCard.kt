package app.gameport.core.designsystem.component

import app.gameport.core.model.PillSize
import app.gameport.core.designsystem.theme.LocalHoverAnimation
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.Art

/** The share of the width the labels at the upper left may take, so they never run under the marks at the upper right. */
private const val TOP_START_SHARE = 0.75f

/**
 * A game as its cover: labels at the upper left, marks at the upper right, the name over the bottom and, under it, [price] (what it costs, or the marks of the cover).
 * A blank [name] draws no shade over the picture. [frame] is how the card stands out while it is pointed at.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CoverCard(
    art: Art,
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    topStart: @Composable FlowRowScope.() -> Unit = {},
    topEnd: @Composable ColumnScope.() -> Unit = {},
    price: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** Null for a cover in a list with no pill above it: it then stands out as the others do, by the player's choice. */
    frame: Modifier? = null,
    /** A band under the picture, on the same card: the state of what the cover stands for. */
    footer: (@Composable () -> Unit)? = null,
) {
    if (frame == null) {
        HighlightedCover(LocalHoverAnimation.current, showPill = false, pillSize = PillSize.MEDIUM, modifier = modifier) { ring, _ ->
            CoverCard(art, name, onClick, Modifier, topStart, topEnd, price, onLongClick, ring, footer)
        }
        return
    }
    if (footer != null) {
        // The same corners as a cover alone, so the ring around it follows them.
        Column(modifier.fillMaxWidth().then(frame).clip(Shapes.Cover).glass(Shapes.Cover).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
            CoverPicture(art, name, Modifier, topStart, topEnd, price)
            Box(Modifier.fillMaxWidth().height(FOOTER_HEIGHT), contentAlignment = Alignment.Center) { footer() }
        }
        return
    }
    CoverPicture(art, name, modifier.then(frame).clip(Shapes.Cover).combinedClickable(onClick = onClick, onLongClick = onLongClick), topStart, topEnd, price)
}

private val FOOTER_HEIGHT = 42.dp

@Composable
private fun CoverPicture(
    art: Art,
    name: String,
    modifier: Modifier,
    topStart: @Composable FlowRowScope.() -> Unit,
    topEnd: @Composable ColumnScope.() -> Unit,
    price: (@Composable () -> Unit)?,
) {
    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).then(modifier)) {
        GameImage(art = art, contentDescription = null, modifier = Modifier.fillMaxSize())
        val named = name.isNotBlank()
        if (named || price != null) {
            val shade = if (named) Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))) else Modifier
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(shade).padding(start = 8.dp, end = 8.dp, top = 26.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (named) Text(name, style = MaterialTheme.typography.labelLarge, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                price?.invoke()
            }
        }
        CornerLabels(Modifier.align(Alignment.TopStart), topStart)
        CornerMarks(Modifier.align(Alignment.TopEnd), topEnd)
    }
}

/** A wide picture of a game with what is laid on its corners. [modifier] gives its size: Steam's header is 460 by 215, and at that shape none of it is cut. */
@Composable
fun BannerPicture(
    art: Art,
    modifier: Modifier = Modifier,
    topStart: @Composable FlowRowScope.() -> Unit = {},
    topEnd: @Composable ColumnScope.() -> Unit = {},
    bottomStart: @Composable BoxScope.() -> Unit = {},
    bottomEnd: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier) {
        GameImage(art = art, contentDescription = null, modifier = Modifier.fillMaxSize())
        CornerLabels(Modifier.align(Alignment.TopStart), topStart)
        CornerMarks(Modifier.align(Alignment.TopEnd), topEnd)
        Box(Modifier.align(Alignment.BottomStart).padding(6.dp), content = bottomStart)
        Box(Modifier.align(Alignment.BottomEnd).padding(6.dp), content = bottomEnd)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CornerLabels(modifier: Modifier, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(TOP_START_SHARE).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
private fun CornerMarks(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(6.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}
