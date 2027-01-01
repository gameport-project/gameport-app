package app.gameport.feature.store

import androidx.compose.foundation.layout.BoxWithConstraints
import app.gameport.core.designsystem.component.coverRing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BannerPicture
import app.gameport.core.designsystem.component.CompatMark
import app.gameport.core.designsystem.component.CoverChip
import app.gameport.core.designsystem.component.PricePill
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.InkMuted
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.ArtSlot

/** A game as its wide picture with, over its foot, the name, what people think of it, its first genres and its price. */
@Composable
internal fun BannerCard(card: StoreCard, genres: List<String>, onClick: () -> Unit) {
    val app = card.app
    Box(Modifier.fillMaxWidth().aspectRatio(HEADER_RATIO).coverRing().clip(Shapes.Cover).clickable(onClick = onClick)) {
        BannerPicture(art = app.art(ArtSlot.HEADER, ArtSlot.CAPSULE, ArtSlot.COVER), modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xE60A0A10))))
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.align(Alignment.TopStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (app.vr) CoverChip(stringResource(R.string.store_filter_vr))
                if (card.isNew) CoverChip(stringResource(R.string.store_chip_new), accent = KindBlue)
                app.unavailableChip()?.let { CoverChip(stringResource(it), accent = CompatOrange) }
                card.sortValue?.let { CoverChip(it, accent = KindBlue) }
            }
            Column(Modifier.align(Alignment.TopEnd).padding(10.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (card.owned) OwnedMark()
                card.level?.let { CompatMark(it, size = 20.dp) }
            }
        }
        BannerFoot(card, genres, Modifier.align(Alignment.BottomStart))
    }
}

/** The name, what players say of it and the price. In a narrow banner the name has its own line, so the price does not cut it. */
@Composable
private fun BannerFoot(card: StoreCard, genres: List<String>, modifier: Modifier) {
    val app = card.app
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
        val narrow = maxWidth < NARROW_FOOT
        val name: @Composable () -> Unit = {
            Text(app.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val reviews: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ReviewShare(app)
                if (!narrow) Text(genres.joinToString(" \u00b7 "), style = MaterialTheme.typography.labelSmall, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (narrow) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                name()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    reviews()
                    card.price?.let { PricePill(it, compact = true) }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    name()
                    reviews()
                }
                card.price?.let { PricePill(it, showInitial = true) }
            }
        }
    }
}

private val NARROW_FOOT = 280.dp

/** The share of positive reviews in the colour of the verdict, or that there are none. */
@Composable
private fun ReviewShare(app: AndroidApp) {
    val percent = app.reviewPercent
    val colour = when {
        percent == null -> InkMuted
        percent >= 80 -> OkGreen
        percent >= 60 -> CompatOrange
        else -> HideRed
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ThumbUp, contentDescription = null, tint = colour, modifier = Modifier.size(13.dp))
        Text(percent?.let { "$it %" } ?: stringResource(R.string.store_no_reviews), style = MaterialTheme.typography.labelMedium, color = colour, maxLines = 1)
    }
}
