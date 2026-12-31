package app.gameport.feature.store

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.component.MediaGallery
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.layout.DetailPage
import app.gameport.core.designsystem.layout.FadingArtwork
import app.gameport.core.designsystem.shell.HeaderBack
import app.gameport.core.designsystem.shell.PageBackdrop
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.AppMedia
import app.gameport.core.model.ArtSlot
import app.gameport.core.model.TourKind

private val ARTWORK_HEIGHT = 320.dp
/** On a short window the picture takes no more than this share of its height. */
private const val ARTWORK_SHARE = 0.65f
private val COVER_MAX_WIDTH = 200.dp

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
    val artworkHeight = minOf(ARTWORK_HEIGHT, (LocalConfiguration.current.screenHeightDp * ARTWORK_SHARE).dp)
    StoreHelpAction(TourKind.STORE_GAME)
    if (app != null) PageBackdrop { FadingArtwork(app.art(ArtSlot.BANNER, ArtSlot.HEADER, ArtSlot.COVER), artworkHeight, Modifier.alpha(0.55f)) }
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                content == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                app == null -> EmptyState(stringResource(R.string.storegame_not_listed)) {
                    SteamButton(null) { onOpenSteam(steamStoreUrl(content.appId), "Steam") }
                }
                else -> DetailPage(
                    title = app.name,
                    cover = {
                        GameImage(
                            art = app.art(ArtSlot.COVER, ArtSlot.HEADER, ArtSlot.BANNER, ArtSlot.CAPSULE),
                            contentDescription = null,
                            modifier = Modifier.widthIn(max = COVER_MAX_WIDTH).fillMaxWidth().aspectRatio(2f / 3f).glass(Shapes.Cover).clip(Shapes.Cover),
                        )
                    },
                    pills = { StoreGamePills(content, app) },
                    facts = { StoreGameByline(app) },
                ) {
                    StoreGameActions(content, app, onGameClick, onAddToLibrary, onOpenSteam, wish, onWish)
                    StoreGameSummary(content.summary, content.tags)
                    if (media != null && !media.isEmpty) {
                        SectionHeader(stringResource(R.string.storemedia_title))
                        MediaGallery(app.appid, media)
                    }
                    // The extra content of the game, as Steam's shop lists it; it comes in the background, so the page is there before it.
                    // While it is asked for, pale blocks hold its place; when the game has none, the section is not there at all.
                    if (dlc.loading || dlc.items.isNotEmpty()) {
                        SectionHeader(stringResource(R.string.storegame_dlc_title))
                        if (dlc.loading) DlcSkeleton() else DlcList(dlc.items, dlc.owned, dlcAdds, onAddDlc, onOpenSteam)
                    }
                    StoreGameDetails(app)
                }
            }
        }
    }
}
