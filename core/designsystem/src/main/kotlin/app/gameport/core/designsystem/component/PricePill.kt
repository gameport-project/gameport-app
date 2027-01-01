package app.gameport.core.designsystem.component

import app.gameport.core.designsystem.theme.Dimens
import androidx.compose.foundation.layout.wrapContentHeight
import app.gameport.core.designsystem.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.gameport.core.model.StorePrice

private val DiscountFill = Color(0xFF3EE58F)
private val DiscountInk = Color(0xFF06210F)
private val InkLight = Color(0xFF1B1F24)

/**
 * What a game costs, in one pill of clear glass: the share off on its own green when it is on sale, then the price, then, when [showInitial] (a wide picture), the price before,
 * struck out. [onLight] is for a light card. A smaller [compact] one fits a narrow cover, without the price before.
 */
@Composable
fun PricePill(price: StorePrice, modifier: Modifier = Modifier, onLight: Boolean = false, compact: Boolean = false, showInitial: Boolean = false) {
    val style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
    val shape = RoundedCornerShape(50)
    val frame = modifier.clip(shape)
        .background(if (onLight) InkLight.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.24f))
        .border(1.dp, if (onLight) InkLight.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.45f), shape)
        .heightIn(min = if (compact) 24.dp else 28.dp)
    val ink = if (onLight) InkLight else Color.White
    // The share off sits inside the pill with the air of the other pills around it.
    val onSale = price is StorePrice.Paid && price.discountPercent > 0
    val height = (if (compact) 24.dp else 28.dp) - Dimens.PillAir * 2
    Row(frame.padding(start = if (onSale) Dimens.PillAir else 4.dp, end = 4.dp, top = Dimens.PillAir, bottom = Dimens.PillAir), horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val edge = if (compact) 3.dp else 6.dp
        when (price) {
            StorePrice.Free -> Text(
                stringResource(R.string.price_free), modifier = Modifier.padding(horizontal = edge), style = style, color = ink, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            )
            is StorePrice.Paid -> {
                if (price.discountPercent > 0) {
                    Text(
                        "\u2212${price.discountPercent} %",
                        modifier = Modifier.clip(shape).background(DiscountFill).heightIn(min = height).wrapContentHeight().padding(horizontal = if (compact) 7.dp else 10.dp),
                        style = style, color = DiscountInk, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    )
                } else {
                    Spacer(Modifier.width(edge / 2))
                }
                Text(price.finalText(), style = style, color = ink, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                if (showInitial && !compact && price.discountPercent > 0) {
                    Text(price.initialText(), style = style, color = ink.copy(alpha = 0.85f), textDecoration = TextDecoration.LineThrough, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(if (compact) 0.dp else edge / 3))
            }
        }
    }
}
