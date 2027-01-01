package app.gameport.feature.store

import app.gameport.core.designsystem.shell.HeaderHelp
import app.gameport.core.model.AndroidApp
import app.gameport.core.designsystem.layout.windowSize
import app.gameport.core.designsystem.layout.detailCoverWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.MediaThumbWidth
import app.gameport.core.designsystem.component.MediaThumbs
import app.gameport.core.designsystem.layout.DetailPage
import app.gameport.core.designsystem.shell.HeaderBack
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.AppMedia
import app.gameport.core.model.ArtSlot
import app.gameport.core.model.TourKind

/**
 * The page of a game of the list of Android versions: its cover over its picture, who made it, what people think of it, what Steam sells it for, what it is, and its
 * details with the languages as Steam shows them. Its own page, not the page of an installed game: nothing here installs, plays or patches.
 */
@Composable
fun StoreGameScreen(onBack: () -> Unit, onGameClick: (Int) -> Unit, onOpenSteam: (url: String, title: String) -> Unit, viewModel: StoreGameViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val media by viewModel.media.collectAsStateWithLifecycle()
    val dlc by viewModel.dlc.collectAsStateWithLifecycle()
    val dlcAdds by viewModel.dlcAdds.collectAsStateWithLifecycle()
    val wish by viewModel.wish.collectAsStateWithLifecycle()
    StoreGameContent(state, onBack, onGameClick, viewModel::onAddToLibrary, media, dlc, dlcAdds, viewModel::onAddDlc, onOpenSteam, wish, viewModel::onToggleWishlist)
}

/** The page of a game on Steam's shop, which the buttons of this page open inside GamePort. */
internal fun steamStoreUrl(appId: Int) = "https://store.steampowered.com/app/$appId"

/** The page from what it shows: the screen feeds it from the catalog, the tour of the page feeds it a made-up game. */
@Composable
internal fun StoreGameContent(
    state: StoreGameUiState,
    onBack: () -> Unit,
    onGameClick: (Int) -> Unit,
    onAddToLibrary: () -> Unit,
    media: AppMedia? = null,
    dlc: StoreGameViewModel.DlcState = StoreGameViewModel.DlcState(),
    dlcAdds: Map<Int, StoreGameViewModel.DlcAdd> = emptyMap(),
    onAddDlc: (Int) -> Unit = {},
    onOpenSteam: (url: String, title: String) -> Unit = { _, _ -> },
    wish: StoreGameViewModel.Wish = StoreGameViewModel.Wish(),
    onWish: () -> Unit = {},
) {
    val content = state as? StoreGameUiState.Content
    val app = content?.app
    HeaderBack(onBack)
    HeaderHelp(TourKind.STORE_GAME)
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                content == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                app == null -> EmptyState(stringResource(R.string.storegame_not_listed)) {
                    SteamButton(null) { onOpenSteam(steamStoreUrl(content.appId), "Steam") }
                }
                else -> StoreGamePage(content, app, media) {
                    StoreGameActions(content, app, onGameClick, onAddToLibrary, onOpenSteam, wish, onWish)
                    StoreGameTabs(content, app, dlc, dlcAdds, onAddDlc, onOpenSteam)
                }
            }
        }
    }
}

/** The cover with the first pictures and trailers beside it, then the name, who made it and the labels. */
@Composable
private fun StoreGamePage(content: StoreGameUiState.Content, app: AndroidApp, media: AppMedia?, sections: @Composable ColumnScope.() -> Unit) {
    val coverWidth = windowSize().detailCoverWidth
    val shown = media?.takeUnless { it.isEmpty }
    DetailPage(
        title = app.name,
        artwork = app.art(ArtSlot.BANNER, ArtSlot.HEADER, ArtSlot.COVER),
        artworkPercent = 100,
        picturesWidth = if (shown == null) null else coverWidth + THUMBS_GAP + MediaThumbWidth,
        cover = {
            Row(horizontalArrangement = Arrangement.spacedBy(THUMBS_GAP)) {
                GameImage(
                    art = app.art(ArtSlot.COVER, ArtSlot.HEADER, ArtSlot.BANNER, ArtSlot.CAPSULE),
                    contentDescription = null,
                    modifier = Modifier.width(coverWidth).aspectRatio(2f / 3f).glass(Shapes.Cover).clip(Shapes.Cover),
                )
                if (shown != null) MediaThumbs(app.appid, shown)
            }
        },
        pills = { StoreGameByline(app) },
        facts = {
            StoreGamePills(content, app)
            Box(Modifier.padding(top = 6.dp)) { StoreGameMultiplayerNote(app) }
        },
        sections = sections,
    )
}

private val THUMBS_GAP = 8.dp
