package app.gameport.feature.store

import app.gameport.core.designsystem.R as DesignR
import app.gameport.core.designsystem.theme.glass
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SkeletonBlock
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Art
import app.gameport.core.steam.FreeLicenseOutcome
import app.gameport.core.sync.StoreDlc

private val DLC_CARD_WIDTH = 208.dp
private val DLC_GAP = 10.dp

/** Steam's header picture, 460 by 215. */
private const val DLC_IMAGE_RATIO = 460f / 215f

/** Cards of the same width, as many on a row as there is room for; they share the line when it cannot hold two of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DlcGrid(content: @Composable (width: Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = if (maxWidth < DLC_CARD_WIDTH * 2 + DLC_GAP) maxWidth else DLC_CARD_WIDTH
        FlowRow(horizontalArrangement = Arrangement.spacedBy(DLC_GAP), verticalArrangement = Arrangement.spacedBy(DLC_GAP)) { content(width) }
    }
}

@Composable
private fun DlcCard(width: Dp, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(width).focusRing(Shapes.Row).glass(Shapes.Row).clip(Shapes.Row).then(modifier), content = content)
}

/**
 * The extra content of the game as Steam's shop lists it, a card each: its picture when it has one, its name, whether the account has it or what it costs, and one button: in
 * the library, added to it when it is free (the account is only written to after the player confirms, as for a game), or its page on Steam. The card itself opens that page too.
 */
@Composable
internal fun DlcList(
    items: List<StoreDlc>,
    owned: Set<Int>,
    adds: Map<Int, StoreGameViewModel.DlcAdd>,
    onAdd: (Int) -> Unit,
    onOpenSteam: (url: String, title: String) -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf<Int?>(null) }
    items.firstOrNull { it.appId == asking }?.let { item -> AddFreeDialog(item.name, onConfirm = { onAdd(item.appId) }, onDismiss = { asking = null }) }
    DlcGrid { width ->
        items.forEach { item ->
            val add = adds[item.appId]
            val has = item.hasBeenAdded(owned, adds)
            val open = { onOpenSteam(steamStoreUrl(item.appId), item.name) }
            DlcCard(width, Modifier.clickable(onClickLabel = stringResource(R.string.storegame_dlc_view), onClick = open)) {
                item.image?.let { GameImage(art = Art(it), contentDescription = null, modifier = Modifier.fillMaxWidth().aspectRatio(DLC_IMAGE_RATIO).clip(Shapes.Row)) }
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            has -> stringResource(R.string.store_owned)
                            item.free -> stringResource(R.string.storegame_free)
                            else -> item.price?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.storegame_price_on_steam, it) }.orEmpty()
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (has) OkGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    OutcomeNote(licenseNote(add?.outcome, added = R.string.storegame_dlc_added))
                    when {
                        has -> OwnedPill(Modifier.fillMaxWidth())
                        item.free -> BusyButton(
                            label = stringResource(if (add?.running == true) R.string.storegame_adding else R.string.storegame_add_free),
                            icon = Icons.Filled.Add,
                            busy = add?.running == true,
                            enabled = add?.running != true,
                            onClick = { asking = item.appId },
                            modifier = Modifier.fillMaxWidth(),
                            primary = add?.running != true,
                        )
                        else -> PillButton(stringResource(R.string.storegame_dlc_view), ImageVector.vectorResource(DesignR.drawable.ic_steam), open, Modifier.fillMaxWidth(), ButtonKind.SECONDARY)
                    }
                }
            }
        }
    }
}

/** The account has this extra content: it had it already, or it was just added from here. */
internal fun StoreDlc.hasBeenAdded(owned: Set<Int>, adds: Map<Int, StoreGameViewModel.DlcAdd>): Boolean {
    val outcome = adds[appId]?.outcome
    return appId in owned || outcome == FreeLicenseOutcome.Added || outcome == FreeLicenseOutcome.AlreadyOwned
}

@Composable
private fun OwnedPill(modifier: Modifier) {
    Row(
        modifier.height(Dimens.Control).background(OkGreen.copy(alpha = 0.18f), Shapes.Pill).border(1.dp, OkGreen.copy(alpha = 0.65f), Shapes.Pill).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = OkGreen, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.storegame_dlc_owned), style = MaterialTheme.typography.titleSmall, color = OkGreen, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Where the extra content will be, while the shop is asked: three pale cards, a picture and a name each. */
@Composable
internal fun DlcSkeleton() {
    DlcGrid { width ->
        repeat(3) {
            DlcCard(width) {
                SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(DLC_IMAGE_RATIO))
                Box(Modifier.padding(10.dp)) { SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(16.dp)) }
            }
        }
    }
}
