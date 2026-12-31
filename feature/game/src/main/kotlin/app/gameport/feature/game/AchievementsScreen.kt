package app.gameport.feature.game

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.EmptyState
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.icon.GoldTrophy
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.designsystem.theme.AchievementGold
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/** Narrow enough for two columns in the window of a headset. */
private val CARD_MIN_WIDTH = 340.dp

/** All the achievements of a game for the account: the unlocked ones first, then the ones left, in the language of the player. */
@Composable
fun AchievementsScreen(onBack: () -> Unit, viewModel: AchievementsViewModel = hiltViewModel()) {
    val list by viewModel.list.collectAsStateWithLifecycle()
    val gameName by viewModel.gameName.collectAsStateWithLifecycle()
    val shown = list

    SubPage(stringResource(R.string.achievements_title), gameName, onBack, mark = { GoldTrophy(44.dp) }) {
        when {
            shown == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            shown.items.isEmpty() -> EmptyState(stringResource(R.string.achievements_empty))
            else -> {
                GlassCard(Modifier.fillMaxWidth().padding(bottom = Dimens.BlockGap)) {
                    Text(stringResource(R.string.achievements_count, shown.unlockedCount, shown.total), style = MaterialTheme.typography.headlineSmall)
                    AchievementsProgress(shown)
                }
                // As many columns as the window has room for; the bottom margin matches the top one.
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = CARD_MIN_WIDTH),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = Dimens.PageBottom),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
                    verticalArrangement = Arrangement.spacedBy(Dimens.BlockGap),
                ) {
                    items(shown.ordered(), key = { it.name }) { achievement ->
                        // Focusable so that a gamepad scrolls the list.
                        var card = Modifier.focusRing(Shapes.Row).focusable().glass(Shapes.Row)
                        if (achievement.unlocked) card = card.border(1.dp, AchievementGold.copy(alpha = 0.6f), Shapes.Row)
                        AchievementRow(shown.appId, achievement, iconSize = 56.dp, modifier = card.padding(12.dp))
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { Text(stringResource(R.string.achievements_source), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}
