package app.gameport.feature.store

import app.gameport.core.designsystem.component.card.Face
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.card.BANNER_DESIGN_WIDTH
import app.gameport.core.designsystem.component.card.CardName
import app.gameport.core.designsystem.component.card.CardPrice
import app.gameport.core.designsystem.component.card.CardShades
import app.gameport.core.designsystem.component.card.GameCardFrame
import app.gameport.core.designsystem.component.card.RollingLine
import app.gameport.core.designsystem.component.card.VerdictMark
import app.gameport.core.designsystem.component.card.rise
import app.gameport.core.model.ArtSlot

/** Under this width the price before a discount gives its room to the name. */
private val NARROW_BANNER = 260.dp

/** A game as its wide picture: the name and the price over its foot, and, while highlighted, a rolling line above them and the wishlist heart. */
@Composable
internal fun BannerCard(card: StoreCard, onClick: () -> Unit) {
    val app = card.app
    GameCardFrame(
        art = app.art(ArtSlot.HEADER, ArtSlot.CAPSULE, ArtSlot.COVER),
        description = app.name,
        onClick = onClick,
        ratio = HEADER_RATIO,
        designWidth = BANNER_DESIGN_WIDTH,
        hoverFace = card.hoverFace,
        hasButtons = !card.owned && card.hoverFace,
    ) { frame ->
        val scale = frame.scale
        val heart = frame.open && !card.owned
        Box(Modifier.fillMaxSize().background(CardShades.banner))
        card.level?.let { VerdictMark(it, Modifier.align(Alignment.TopStart).padding(8.dp), size = 26.dp) }
        // The tags make room for the heart.
        val room by animateDpAsState(if (heart) 44.dp else 8.dp, label = "banner tags")
        Row(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = room), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StoreTags(card, scale, 26.dp)
            if (card.isNew) NewTag(26.dp, scale)
        }
        if (!card.owned) {
            frame.Face(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                WishHeart(card, frame.firstButton.rise(frame.open, delayMillis = 120, from = 0.dp, fromScale = 0.4f, damping = 0.5f), 28.dp)
            }
        }
        frame.Face(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 42.dp)) {
            RollingLine(storeLines(card), rolling = true, scale = scale, modifier = Modifier.rise(frame.open, from = 8.dp))
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 10.dp, end = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { CardName(app.name, scale, maxLines = 1) }
            CardPrice(card.price, card.owned, card.coming, showInitial = frame.width >= NARROW_BANNER)
        }
    }
}
