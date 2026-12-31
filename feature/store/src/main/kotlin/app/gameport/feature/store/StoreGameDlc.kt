package app.gameport.feature.store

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
import androidx.compose.material.icons.filled.LibraryAdd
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
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.SkeletonBlock
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Art
import app.gameport.core.steam.FreeLicenseOutcome
import app.gameport.core.sync.StoreDlc

private val DLC_CARD_MIN_WIDTH = 240.dp

/** Steam's header picture, 460 by 215. */
private const val DLC_IMAGE_RATIO = 460f / 215f

/** Cards of the same width, as many on a row as there is room for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DlcGrid(content: @Composable (width: Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + Dimens.BlockGap) / (DLC_CARD_MIN_WIDTH + Dimens.BlockGap)).toInt().coerceAtLeast(1)
        val width = (maxWidth - Dimens.BlockGap * (columns - 1)) / columns
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap), verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap)) { content(width) }
    }
}

/**
 * The extra content of the game as Steam's shop lists it, a card each: its picture when it has one, its name, a button to add it to the library when it is free (the account
 * is only written to after the player confirms, as for a game), and its page on Steam, with its price, which opens inside GamePort.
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
            val has = item.appId in owned || add?.outcome == FreeLicenseOutcome.Added || add?.outcome == FreeLicenseOutcome.AlreadyOwned
            GlassCard(Modifier.width(width)) {
                item.image?.let { GameImage(art = Art(it), contentDescription = null, modifier = Modifier.fillMaxWidth().aspectRatio(DLC_IMAGE_RATIO)) }
                Text(item.name, style = MaterialTheme.typography.titleSmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                OutcomeNote(licenseNote(add?.outcome, added = R.string.storegame_dlc_added))
                // The account already has it: said in green where the button to add it would be.
                if (has) OwnedPill(Modifier.fillMaxWidth())
                if (item.free && !has) {
                    BusyButton(
                        label = stringResource(if (add?.running == true) R.string.storegame_adding else R.string.storegame_add),
                        icon = Icons.Filled.LibraryAdd,
                        busy = add?.running == true,
                        enabled = add?.running != true,
                        onClick = { asking = item.appId },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                SteamLabelButton(
                    price = if (item.free) stringResource(R.string.storegame_free) else item.price,
                    kind = ButtonKind.SECONDARY,
                    onClick = { onOpenSteam(steamStoreUrl(item.appId), item.name) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun OwnedPill(modifier: Modifier) {
    Row(
        modifier.height(Dimens.Control).background(OkGreen.copy(alpha = 0.22f), Shapes.Pill).border(1.dp, OkGreen, Shapes.Pill).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = OkGreen, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.storegame_dlc_owned), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Where the extra content will be, while the shop is asked: three pale cards, a picture and a name each. */
@Composable
internal fun DlcSkeleton() {
    DlcGrid { width ->
        repeat(3) {
            GlassCard(Modifier.width(width)) {
                SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(DLC_IMAGE_RATIO))
                Column { SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(16.dp)) }
            }
        }
    }
}
