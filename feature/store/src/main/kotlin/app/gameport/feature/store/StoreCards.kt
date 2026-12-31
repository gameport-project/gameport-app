package app.gameport.feature.store

import app.gameport.core.designsystem.component.CoverChip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.BannerPicture
import app.gameport.core.designsystem.component.CompatBadge
import app.gameport.core.designsystem.component.CompatMark
import app.gameport.core.designsystem.component.CoverCard
import app.gameport.core.designsystem.component.PricePill
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.designsystem.theme.MintGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.ArtSlot
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.StorePrice

private val LIST_ROW_HEIGHT = 96.dp
private val PROMO_WIDTH = 250.dp

/** Steam's header picture, 460 by 215. */
private const val HEADER_RATIO = 460f / 215f

/** What a card of the list says of its game. */
internal class StoreCard(
    val app: AndroidApp,
    val owned: Boolean,
    val isNew: Boolean,
    val level: CompatLevel?,
    val price: StorePrice?,
    val sortValue: String?,
    val deviceKind: String,
)

/** Tells [onChange] when the pointer is over the content or it has the focus, so the page can show the game's picture behind. */
@Composable
internal fun Pointable(onChange: (Boolean) -> Unit, content: @Composable (pointed: Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val on = hovered || focused
    LaunchedEffect(on) { onChange(on) }
    Box(Modifier.hoverable(source).onFocusChanged { focused = it.hasFocus }) { content(on) }
}

/** The labels of a game at the upper left of its picture: VR, new. */
@Composable
private fun KindChips(vr: Boolean, isNew: Boolean) {
    if (vr) CoverChip(stringResource(R.string.store_filter_vr))
    if (isNew) CoverChip(stringResource(R.string.store_chip_new), accent = KindBlue)
}

@Composable
internal fun GameCover(card: StoreCard, onClick: () -> Unit) {
    val app = card.app
    CoverCard(
        art = app.art(ArtSlot.COVER, ArtSlot.HEADER, ArtSlot.BANNER, ArtSlot.CAPSULE),
        name = app.name,
        onClick = onClick,
        topStart = {
            KindChips(app.vr, card.isNew)
            app.unavailableChip()?.let { CoverChip(stringResource(it), accent = CompatOrange) }
            card.sortValue?.let { CoverChip(it, accent = KindBlue) }
        },
        topEnd = {
            if (card.owned) OwnedMark()
            card.level?.let { CompatMark(it, size = 20.dp) }
        },
        price = card.price?.let { price -> { PricePill(price, compact = true) } },
    )
}

/** A narrow card: the picture on top and the text under it. The cards of a row have the same height. */
@Composable
internal fun StackedGameCard(card: StoreCard, narrow: Boolean, pointed: Boolean, onClick: () -> Unit) {
    val app = card.app
    Column(Modifier.fillMaxWidth().focusRing(Shapes.Card).glass(Shapes.Card).clickable(onClick = onClick)) {
        BannerPicture(
            art = app.art(ArtSlot.HEADER, ArtSlot.CAPSULE, ArtSlot.COVER),
            modifier = Modifier.fillMaxWidth().aspectRatio(HEADER_RATIO),
            topStart = { KindChips(app.vr, card.isNew) },
            topEnd = {
                if (card.owned) OwnedMark()
                card.level?.let { CompatBadge(it, card.deviceKind, pointed) }
            },
            // What the list is placed by, at the bottom left, in blue, so the order can be read down the list.
            bottomStart = { card.sortValue?.let { CoverChip(it, accent = KindBlue) } },
            bottomEnd = { card.price?.let { PricePill(it, compact = narrow, showInitial = !narrow) } },
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Two lines kept for the name, a short one included, so the cards of a row line up.
            Text(app.name, style = MaterialTheme.typography.labelLarge, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Rating(app, small = true, showCount = !narrow)
            }
        }
    }
}

/** A wide card: the picture at the left and the text at its right. */
@Composable
internal fun GameRow(card: StoreCard, pointed: Boolean, onClick: () -> Unit) {
    val app = card.app
    Row(Modifier.fillMaxWidth().height(LIST_ROW_HEIGHT).focusRing(Shapes.Card).glass(Shapes.Card).clickable(onClick = onClick)) {
        BannerPicture(
            art = app.art(ArtSlot.HEADER, ArtSlot.CAPSULE, ArtSlot.COVER),
            modifier = Modifier.width(LIST_ROW_HEIGHT * HEADER_RATIO).fillMaxHeight(),
            topStart = { KindChips(app.vr, card.isNew) },
            topEnd = { if (card.owned) OwnedMark() },
            bottomStart = { card.sortValue?.let { CoverChip(it, accent = KindBlue) } },
            bottomEnd = { card.level?.let { CompatBadge(it, card.deviceKind, pointed) } },
        )
        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            Text(app.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                app.unavailableChip()?.let { Text(stringResource(it), style = MaterialTheme.typography.labelSmall, color = CompatOrange, modifier = Modifier.padding(end = 8.dp)) }
                Rating(app, small = true)
                Spacer(Modifier.weight(1f))
                card.price?.let { PricePill(it) }
            }
        }
    }
}

/** The games on sale that the account does not have, as a low row of cards above the list. */
@Composable
internal fun PromoRail(
    apps: List<AndroidApp>,
    prices: Map<Int, StorePrice>,
    levels: Map<Int, CompatLevel>,
    deviceKind: String,
    onPointed: (AndroidApp, Boolean) -> Unit,
    onOpen: (Int) -> Unit,
) {
    Column(Modifier.padding(bottom = 4.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(stringResource(R.string.store_promos), icon = Icons.Filled.LocalOffer, color = MintGreen)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(apps, key = { it.appid }) { app ->
                Pointable({ on -> onPointed(app, on) }) { pointed ->
                    Column(Modifier.width(PROMO_WIDTH).focusRing(Shapes.Card).glass(Shapes.Card).clickable { onOpen(app.appid) }) {
                        BannerPicture(
                            art = app.art(ArtSlot.HEADER, ArtSlot.CAPSULE, ArtSlot.COVER),
                            modifier = Modifier.fillMaxWidth().aspectRatio(HEADER_RATIO),
                            topStart = { if (app.vr) CoverChip(stringResource(R.string.store_filter_vr)) },
                            topEnd = { levels[app.appid]?.let { CompatBadge(it, deviceKind, pointed) } },
                            bottomEnd = { prices[app.appid]?.let { PricePill(it, showInitial = true) } },
                        )
                        Text(app.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}
