package app.gameport.feature.store

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.card.CardPrice
import app.gameport.core.designsystem.component.card.RollingLine
import app.gameport.core.designsystem.component.card.VerdictMark
import app.gameport.core.designsystem.component.card.verdictLine
import app.gameport.core.designsystem.component.coverRing
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.ArtSlot

private val ROW_HEIGHT = 66.dp

/** Under this width the picture is smaller and the price before a discount is left out, so the name keeps its room. */
private val NARROW_ROW = 440.dp

/**
 * A game as a line of the list: its picture, its name, a line that rolls while highlighted, the wishlist heart and the price. Highlighted, it is ringed without growing:
 * a line this wide would grow over the one beside it.
 */
@Composable
internal fun GameRow(card: StoreCard, pointed: Boolean, onClick: () -> Unit) {
    val app = card.app
    val row = remember { FocusRequester() }
    val heart = remember { FocusRequester() }
    val wishable = pointed && !card.owned
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < NARROW_ROW
        Row(
            Modifier.fillMaxWidth().height(ROW_HEIGHT).coverRing(zoom = 1f).clip(Shapes.Cover).background(Color.White.copy(alpha = 0.07f))
                .focusRequester(row).focusProperties { if (wishable) right = heart }.clickable(onClick = onClick).padding(end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(if (narrow) 10.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameImage(
                art = app.art(ArtSlot.HEADER, ArtSlot.CAPSULE, ArtSlot.COVER), contentDescription = null,
                modifier = Modifier.width(if (narrow) ROW_HEIGHT * 1.4f else ROW_HEIGHT * HEADER_RATIO).fillMaxHeight(),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(app.name, Modifier.weight(1f, fill = false), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    card.level?.let { VerdictMark(it, size = 22.dp) }
                    if (card.isNew) NewTag(22.dp, 1f)
                    StoreTags(card, 1f, 22.dp)
                }
                val first = reviewLine(app).let { if (card.genres.isEmpty()) it else it.copy(text = it.text + " \u00b7 " + card.genres.joinToString(" \u00b7 ")) }
                RollingLine(listOfNotNull(first, verdictLine(card.level, card.deviceKind), lowestLine(card)), rolling = pointed)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (wishable) WishHeart(card, Modifier.focusRequester(heart).focusProperties { left = row })
                CardPrice(card.price, card.owned, card.coming, showInitial = !narrow)
            }
        }
    }
}
