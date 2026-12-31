package app.gameport.feature.store

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.SkeletonBlock
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.GoodPriceGreen
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.Ink
import app.gameport.core.designsystem.theme.MintGreen
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.UsualPriceGrey
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.PriceVerdict
import app.gameport.core.model.StorePrice
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The figures of the price: today's, with whether it is worth it, when there is a sale or a verdict to tell; then the lowest price seen and the last sale, once the
 * history is more than its first reading.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorePriceStats(content: StoreGameUiState.Content, app: AndroidApp) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (app.hasStorePage) TodayPrice(content.price, content.story?.verdict(content.price))
        if (content.storyLoading) {
            SkeletonBlock(Modifier.width(110.dp).height(40.dp))
            SkeletonBlock(Modifier.width(130.dp).height(40.dp))
        }
        val story = content.story?.takeIf { !content.storyLoading && it.lines >= 2 } ?: return@FlowRow
        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        Stat(stringResource(R.string.storegame_price_lowest), story.amount(story.lowestCents)) {
            Fine(story.lowestDiscount?.let { stringResource(R.string.storegame_price_lowest_fine, it, story.lowestFrom.format(date)) } ?: story.lowestFrom.format(date))
        }
        val sale = story.lastSale
        // The only colour is a small dot before the sale: green while it is on, amber once it is over.
        Stat(
            stringResource(R.string.storegame_price_last_sale),
            if (sale == null) stringResource(R.string.storegame_price_no_sale) else stringResource(R.string.storegame_price_sale_value, sale.discountPercent),
            dot = if (sale == null) null else if (sale.ongoing) OkGreen else CompatOrange,
        ) {
            if (sale != null) {
                Fine(
                    when {
                        sale.ongoing && sale.to != null -> stringResource(R.string.storegame_price_sale_fine_until, story.amount(sale.priceCents), sale.to!!.format(date))
                        sale.ongoing -> stringResource(R.string.storegame_price_sale_fine_on, story.amount(sale.priceCents))
                        else -> stringResource(R.string.storegame_price_sale_fine_past, story.amount(sale.priceCents), sale.from.format(date))
                    },
                )
            }
        }
    }
}

/** Today's price with the share off and whether it is worth it. Nothing when there is neither. */
@Composable
private fun TodayPrice(price: StorePrice?, verdict: PriceVerdict?) {
    val paid = price as? StorePrice.Paid ?: return
    val sale = paid.discountPercent.takeIf { it > 0 }
    if (sale == null && verdict == null) return
    Stat(stringResource(R.string.storegame_price_today), paid.finalText()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (sale != null) Text("\u2212$sale %", style = MaterialTheme.typography.labelMedium, color = MintGreen, fontWeight = FontWeight.SemiBold)
            // Without a verdict (no history), the share off alone says little: it is given with the price it comes from.
            if (sale != null && verdict == null) Fine(stringResource(R.string.storegame_price_instead_of, paid.initialText()))
            if (verdict != null) VerdictPill(verdict)
        }
    }
}

@Composable
private fun VerdictPill(verdict: PriceVerdict) {
    val (words, colour) = when (verdict) {
        PriceVerdict.LOWEST -> R.string.storegame_verdict_lowest to OkGreen
        PriceVerdict.GREAT -> R.string.storegame_verdict_great to OkGreen
        PriceVerdict.GOOD -> R.string.storegame_verdict_good to GoodPriceGreen
        PriceVerdict.FAIR -> R.string.storegame_verdict_fair to CompatOrange
        PriceVerdict.WAIT -> R.string.storegame_verdict_wait to HideRed
        PriceVerdict.USUAL -> R.string.storegame_verdict_usual to UsualPriceGrey
    }
    Row(
        Modifier.border(1.dp, colour.copy(alpha = 0.65f), Shapes.Pill).padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(colour, CircleShape))
        Text(stringResource(words), style = MaterialTheme.typography.labelMedium, color = Ink, maxLines = 1)
    }
}

/** A small pale label over its figure, and a fine word under it. */
@Composable
private fun Stat(label: String, value: String, dot: Color? = null, fine: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) Box(Modifier.size(6.dp).background(dot, CircleShape))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(value, style = MaterialTheme.typography.titleLarge, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
        fine()
    }
}

@Composable
private fun Fine(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
