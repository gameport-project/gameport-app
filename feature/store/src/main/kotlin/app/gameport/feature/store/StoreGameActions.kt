package app.gameport.feature.store

import app.gameport.core.designsystem.theme.HideRed
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.shell.TourIds
import app.gameport.core.designsystem.shell.tourTarget
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.StorePrice
import app.gameport.core.steam.WishlistOutcome

/** What can be done with the game, and what Steam sells it for, on one strip: the buttons, then the figures at the far end. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreGameActions(
    content: StoreGameUiState.Content,
    app: AndroidApp,
    onGameClick: (Int) -> Unit,
    onAdd: () -> Unit,
    onOpenSteam: (url: String, title: String) -> Unit,
    wish: StoreGameViewModel.Wish,
    onWish: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                Modifier.tourTarget(TourIds.STOREGAME_BUTTONS),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                // Not for a game whose store page is gone: the button would open nothing. The page opens inside GamePort, with the account signed in.
                if (app.hasStorePage) SteamButton(content.price) { onOpenSteam(steamStoreUrl(app.appid), app.name) }
                if (!content.owned && content.price == StorePrice.Free) AddToLibrary(content, app, onAdd)
                // A game the account does not have can be put on its wishlist, and taken off it again; one it has needs no wish.
                if (!content.owned) WishlistButton(wish, onWish)
                // A game of the library: the way to its page there.
                if (content.inLibrary) PillButton(stringResource(R.string.storegame_open_library), Icons.Outlined.GridView, { onGameClick(content.appId) })
            }
            StorePriceStats(content, app)
        }
    }
}

/** Puts the game on the wishlist of the signed-in account, or takes it off when it is on it, in one tap and without leaving the page. */
@Composable
private fun WishlistButton(wish: StoreGameViewModel.Wish, onWish: () -> Unit) {
    val note = when (wish.outcome) {
        WishlistOutcome.NotConnected -> R.string.storegame_add_not_connected
        WishlistOutcome.Failed -> if (wish.wished) R.string.storegame_unwish_failed else R.string.storegame_wish_failed
        else -> null
    }
    ButtonWithNote(note) {
        BusyButton(
            label = stringResource(
                when {
                    wish.checking -> R.string.storegame_wish_checking
                    wish.running -> if (wish.wished) R.string.storegame_removing else R.string.storegame_adding
                    wish.wished -> R.string.storegame_unwish
                    else -> R.string.storegame_wish
                },
            ),
            icon = if (wish.wished) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            accent = HideRed.takeIf { wish.wished },
            busy = wish.running || wish.checking,
            enabled = !wish.running && !wish.checking,
            onClick = onWish,
        )
    }
}

/** The button that adds a free game or demo to the library, and what came of it. Nothing is bought: it is only offered for what costs nothing. */
@Composable
private fun AddToLibrary(content: StoreGameUiState.Content, app: AndroidApp, onAdd: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) AddFreeDialog(app.name, onConfirm = onAdd, onDismiss = { asking = false })
    ButtonWithNote(licenseNote(content.added)) {
        BusyButton(
            label = stringResource(if (content.adding) R.string.storegame_adding else R.string.storegame_add),
            icon = Icons.Filled.LibraryAdd,
            busy = content.adding,
            enabled = !content.adding,
            onClick = { asking = true },
        )
    }
}
