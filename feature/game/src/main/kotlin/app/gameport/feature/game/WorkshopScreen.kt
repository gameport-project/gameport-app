package app.gameport.feature.game

import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal fun workshopUrl(appId: Int) = "https://steamcommunity.com/app/$appId/workshop/"

/**
 * The Workshop of a game: Steam's own page, with the account already signed in (no new sign-in, see [WorkshopViewModel]), in the browser GamePort has for the pages of Steam
 * ([SteamBrowser]). The button at the top right gets back to the game without leaving GamePort: the game is started again, or brought to the front when it is still running.
 */
@Composable
fun WorkshopScreen(onBack: () -> Unit, viewModel: WorkshopViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val name by viewModel.gameName.collectAsStateWithLifecycle()
    val running by viewModel.gameRunning.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SteamBrowser(
        title = stringResource(R.string.workshop_title),
        subtitle = name,
        hint = stringResource(R.string.workshop_hint),
        startUrl = workshopUrl(viewModel.appId),
        state = state,
        onRetry = viewModel::load,
        onBack = onBack,
        mark = Icons.Filled.Hardware,
        action = {
            val toGame = { viewModel.launchIntent()?.let { runCatching { context.startActivity(it) } }; Unit }
            // A game still there is gone back to (glass button); one that is not is launched (the filled button, as on the game's page).
            PillButton(
                stringResource(if (running) R.string.workshop_back_to_game else R.string.workshop_launch_game),
                Icons.Filled.PlayArrow,
                toGame,
                kind = if (running) ButtonKind.SECONDARY else ButtonKind.PRIMARY,
            )
        },
    )
}
