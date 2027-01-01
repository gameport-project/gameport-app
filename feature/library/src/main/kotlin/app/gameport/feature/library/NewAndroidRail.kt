package app.gameport.feature.library

import app.gameport.core.designsystem.component.coverRing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import app.gameport.core.designsystem.component.SectionLink
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.NewRailSize
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.PricePill
import app.gameport.core.model.StorePrice
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.ArtSlot

private const val NARROW_SHARE = 0.85f

/** The proportions of the picture of a banner by size: the header Steam publishes for every app, then wider and wider hero pictures. */
private fun ratioOf(size: NewRailSize) = when (size) {
    NewRailSize.COMPACT -> 2.14f
    NewRailSize.MEDIUM -> 2.4f
    NewRailSize.WIDE -> 3.0f
}

/** How tall the banners are next to a cover: a bit more than half its width, so well under the height of the covers (1.5 times their width). */
private const val HEIGHT_OF_COVER_WIDTH = 0.62f

/** The share of the width a banner takes, once the size is not the compact one: the next game stays in sight beside a wide one. */
private fun shareOf(size: NewRailSize) = when (size) {
    NewRailSize.COMPACT -> 0f
    NewRailSize.MEDIUM -> 0.45f
    NewRailSize.WIDE -> 0.8f
}

/**
 * The games whose Android version arrived this week, as a row of banners above the covers: low as the covers by default, or wider up to nearly the
 * whole width. A game of the library and a game the account does not have are shown alike: both lead to the page of the game.
 */
@Composable
internal fun NewAndroidRail(apps: List<AndroidApp>, prices: Map<Int, StorePrice>, coverWidth: Dp, size: NewRailSize, onHighlight: (AndroidApp?) -> Unit, onSeeAll: () -> Unit, onClick: (Int) -> Unit) {
    Column {
        val side = pageSide()
        SectionHeader(stringResource(R.string.library_row_new_android), Modifier.padding(horizontal = side).padding(bottom = 6.dp), icon = Icons.Outlined.AutoAwesome, caps = false, trailing = { SectionLink(stringResource(R.string.library_see_all), onSeeAll) })
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val ratio = ratioOf(size)
            // A narrow window has no room for two banners side by side: the wide sizes take nearly all of it.
            val share = if (maxWidth < Dimens.CompactWidth) NARROW_SHARE else shareOf(size)
            val width = if (size == NewRailSize.COMPACT) coverWidth * HEIGHT_OF_COVER_WIDTH * ratio else (maxWidth - side * 2) * share
            val height = width / ratio
            LazyRow(
                contentPadding = PaddingValues(horizontal = side),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(apps, key = { it.appid }) { app -> Banner(app, prices[app.appid], width, height, size, onHighlight, onClick) }
            }
        }
    }
}

@Composable
internal fun Banner(app: AndroidApp, price: StorePrice?, width: Dp, height: Dp, size: NewRailSize, onHighlight: (AndroidApp?) -> Unit, onClick: (Int) -> Unit, ring: Modifier = Modifier.coverRing()) {
    val shape = RoundedCornerShape(14.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pointed = hovered
    LaunchedEffect(pointed) { if (pointed) onHighlight(app) }
    Box(
        Modifier
            .height(height)
            .width(width)
            .then(ring)
            .glass(shape)
            .clip(shape)
            .hoverable(source)
            // Not focusable: a focused banner is brought into view, and the row scrolled by itself when the pointer touched a banner cut by the edge.
            .pointerInput(app.appid) { detectTapGestures { onClick(app.appid) } }
            .semantics(mergeDescendants = true) { role = Role.Button; onClick { onClick(app.appid); true } },
    ) {
        val wide = size != NewRailSize.COMPACT
        // A wide banner shows the hero picture; the compact one the header, which has the proportions of the box.
        val art = if (wide) app.art(ArtSlot.BANNER, ArtSlot.HEADER, ArtSlot.COVER) else app.art(ArtSlot.HEADER, ArtSlot.BANNER, ArtSlot.COVER)
        GameImage(art = art, contentDescription = null, modifier = Modifier.fillMaxWidth().height(height))
        // The price is at the bottom right of a wide picture, at the top left where the banner is small.
        val onTop = !wide || isCompactWindow()
        // The name stays readable on any picture.
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))).padding(start = 10.dp, top = if (wide) 40.dp else 16.dp, bottom = if (wide) 12.dp else 6.dp, end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(app.name, Modifier.weight(1f), style = if (wide) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!onTop) price?.let { PricePill(it, showInitial = true) }
        }
        if (onTop) price?.let { PricePill(it, modifier = Modifier.align(Alignment.TopStart).padding(8.dp), compact = !wide) }
        if (app.vr) {
            GlassChip(stringResource(R.string.library_tab_vr), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp), verticalPadding = 2.dp)
        }
    }
}
