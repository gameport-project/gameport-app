package app.gameport.core.designsystem.component.card

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.StorePrice

/** Today's price on a card of the store, or that the game is in the library, or still to come. Nothing when none of it is known. */
@Composable
fun CardPrice(
    price: StorePrice?,
    owned: Boolean,
    coming: Boolean,
    modifier: Modifier = Modifier,
    /** The price before the discount, struck through, where there is room for it. */
    showInitial: Boolean = false,
    showDiscount: Boolean = true,
    /** The height of the pill, what stands in it following. */
    height: Dp = PILL_HEIGHT,
) {
    val scale = height / PILL_HEIGHT
    when {
        owned -> Pill(modifier, scale, CardColors.Ready, edge = false) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = CardColors.SaleInk, modifier = Modifier.size(14.dp * scale))
            Words(stringResource(R.string.card_in_library), scale, CardColors.SaleInk)
        }
        coming -> Pill(modifier, scale) { Words(stringResource(R.string.card_coming_soon), scale) }
        price is StorePrice.Free -> Pill(modifier, scale) { Words(stringResource(R.string.price_free), scale) }
        price is StorePrice.Paid -> {
            val discounted = price.discountPercent > 0 && showDiscount
            Pill(modifier, scale, start = if (discounted) 3.dp else 12.dp, end = if (discounted) 9.dp else 12.dp) {
                if (discounted) {
                    Box(Modifier.height(22.dp * scale).clip(Shapes.Pill).background(CardColors.Sale).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text("\u2212${price.discountPercent} %", color = CardColors.SaleInk, fontSize = 10.5.sp * scale, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
                Words(price.finalText(), scale, modifier = Modifier.padding(start = if (discounted) 3.dp else 0.dp))
                if (showInitial && price.discountPercent > 0) {
                    Text(price.initialText(), color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp * scale, textDecoration = TextDecoration.LineThrough, maxLines = 1)
                }
            }
        }
    }
}

private val PILL_HEIGHT = 30.dp

@Composable
private fun Pill(
    modifier: Modifier,
    scale: Float,
    fill: Color = Color(0x66000000),
    edge: Boolean = true,
    start: Dp = 12.dp,
    end: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    val look = modifier.height(PILL_HEIGHT * scale).clip(Shapes.Pill).background(fill)
    // The clear glass of the mockup over a darkened picture: a dark base under a light film.
    Row(
        (if (edge) look.background(Color.White.copy(alpha = 0.14f)).border(1.dp, Color.White.copy(alpha = 0.45f), Shapes.Pill) else look).padding(start = start, end = end),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun Words(text: String, scale: Float, color: Color = Color.White, modifier: Modifier = Modifier) {
    Text(text, modifier, color = color, fontSize = 12.sp * scale, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
