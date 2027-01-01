package app.gameport.feature.store

import app.gameport.core.designsystem.component.card.Face
import app.gameport.core.designsystem.component.card.HIGHLIGHT_DWELL_MS
import kotlinx.coroutines.delay
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.card.CardColors
import app.gameport.core.designsystem.component.card.CardLine
import app.gameport.core.designsystem.component.card.CardName
import app.gameport.core.designsystem.component.card.CardPrice
import app.gameport.core.designsystem.component.card.CardShades
import app.gameport.core.designsystem.component.card.CardTag
import app.gameport.core.designsystem.component.card.COMPACT_COVER
import app.gameport.core.designsystem.component.card.GameCardFrame
import app.gameport.core.designsystem.component.card.HeartButton
import app.gameport.core.designsystem.component.card.LineIcon
import app.gameport.core.designsystem.component.card.RollingLine
import app.gameport.core.designsystem.component.card.VerdictMark
import app.gameport.core.designsystem.component.card.rise
import app.gameport.core.designsystem.component.card.verdictLine
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.ArtSlot
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.StorePrice

/** Steam's header picture, 460 by 215. */
internal const val HEADER_RATIO = 460f / 215f

/** What a card of the list says of its game. */
internal class StoreCard(
    val app: AndroidApp,
    val owned: Boolean,
    val isNew: Boolean,
    val level: CompatLevel?,
    val price: StorePrice?,
    val sortValue: String?,
    val deviceKind: String,
    val genres: List<String> = emptyList(),
    val wished: Boolean = false,
    /** The lowest price seen, written, once the card was highlighted and the history of the price says one. */
    val lowest: String? = null,
    val hoverFace: Boolean = true,
    val onToggleWish: () -> Unit = {},
) {
    val coming: Boolean get() = app.isComing && app.withdrawal == null
}

/** Tells [onChange] when the pointer is over the content or it has the focus, so the page can show the game's picture behind, and [onDwell] when it stays there. */
@Composable
internal fun Pointable(onChange: (Boolean) -> Unit, onDwell: () -> Unit = {}, content: @Composable (pointed: Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val on = hovered || focused
    LaunchedEffect(on) {
        onChange(on)
        if (on) {
            delay(HIGHLIGHT_DWELL_MS)
            onDwell()
        }
    }
    Box(Modifier.hoverable(source).onFocusChanged { focused = it.hasFocus }) { content(on) }
}

/** What people think of a game, as a line. */
@Composable
internal fun reviewWords(app: AndroidApp): String =
    app.reviewPercent?.let { stringResource(R.string.store_card_positive, it) } ?: stringResource(R.string.store_no_reviews)

@Composable
internal fun reviewLine(app: AndroidApp): CardLine = CardLine(reviewWords(app), LineIcon.Vector(Icons.Filled.Star), CardColors.Gold)

@Composable
internal fun lowestLine(card: StoreCard): CardLine? =
    card.lowest?.takeIf { card.price is StorePrice.Paid }?.let { CardLine(stringResource(R.string.store_card_lowest, it), LineIcon.Vector(Icons.AutoMirrored.Filled.TrendingDown), CardColors.Ready) }

/** The lines of a cover and of a banner. A game still to come says so instead of what players say of it. */
@Composable
internal fun storeLines(card: StoreCard): List<CardLine> {
    val first = if (card.coming) CardLine(stringResource(R.string.store_card_not_out), LineIcon.Vector(Icons.Filled.Schedule), CardColors.Info) else verdictLine(card.level, card.deviceKind)
    val genres = card.genres.takeIf { it.isNotEmpty() }?.let { CardLine(it.joinToString(" \u00b7 "), LineIcon.Vector(Icons.Filled.LocalOffer), CardColors.Neutral) }
    return listOfNotNull(first, reviewLine(card.app), lowestLine(card), genres)
}

/** The tags of a card besides "New": what the list is ordered by, and what is gone of a game that was withdrawn. */
@Composable
internal fun StoreTags(card: StoreCard, scale: Float, height: androidx.compose.ui.unit.Dp) {
    card.sortValue?.let { CardTag(it, fill = CardColors.TagFill, height = height, scale = scale) }
    if (card.app.withdrawal != null) card.app.unavailableChip()?.let { CardTag(stringResource(it), height = height, scale = scale) }
}

@Composable
internal fun NewTag(height: androidx.compose.ui.unit.Dp, scale: Float, modifier: Modifier = Modifier) {
    CardTag(stringResource(R.string.store_chip_new), modifier, fill = CardColors.NewFill, height = height, scale = scale)
}

/** The wishlist heart of a card: none for a game already in the library. */
@Composable
internal fun WishHeart(card: StoreCard, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 30.dp) {
    HeartButton(card.wished, stringResource(if (card.wished) R.string.storegame_unwish else R.string.storegame_wish), card.onToggleWish, modifier, size)
}

@Composable
internal fun GameCover(card: StoreCard, onClick: () -> Unit) {
    val app = card.app
    GameCardFrame(
        art = app.art(ArtSlot.COVER, ArtSlot.HEADER, ArtSlot.BANNER, ArtSlot.CAPSULE),
        description = app.name,
        onClick = onClick,
        hoverFace = card.hoverFace,
        hasButtons = !card.owned && card.hoverFace,
    ) { frame ->
        val scale = frame.scale
        val compact = frame.width < COMPACT_COVER
        Box(Modifier.fillMaxSize().background(CardShades.store))
        card.level?.let { VerdictMark(it, Modifier.align(Alignment.TopStart).padding(8.dp * scale), size = 26.dp * scale) }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp * scale), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (card.isNew) NewTag(26.dp * scale, scale)
            StoreTags(card, scale, 26.dp * scale)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 6.dp * scale, end = 6.dp * scale, bottom = 8.dp * scale),
            verticalArrangement = Arrangement.spacedBy(4.dp * scale),
        ) {
            CardName(app.name, scale, Modifier.padding(horizontal = 2.dp).rise(frame.open))
            if (!compact) frame.Face(folds = true) { RollingLine(storeLines(card), rolling = true, modifier = Modifier.padding(horizontal = 2.dp).rise(frame.open, delayMillis = 50), scale = scale) }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { CardPrice(card.price, card.owned, card.coming, showDiscount = !compact, height = 30.dp * scale) }
                if (!card.owned) frame.Face { WishHeart(card, frame.firstButton.rise(frame.open, delayMillis = 120, from = 0.dp, fromScale = 0.4f, damping = 0.5f), 30.dp * scale) }
            }
        }
    }
}
