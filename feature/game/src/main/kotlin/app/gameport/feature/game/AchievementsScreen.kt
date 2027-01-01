package app.gameport.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.gameport.core.designsystem.component.MarkTile
import app.gameport.core.designsystem.component.SectionTab
import app.gameport.core.designsystem.component.SectionTabs
import app.gameport.core.model.AchievementList
import kotlin.math.roundToInt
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
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.layout.SubPage
import app.gameport.core.designsystem.theme.AchievementGold
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.designsystem.theme.glass

/** From this width the list has two columns, as in the window of a headset. */
private val TWO_COLUMNS_FROM = 700.dp

private enum class AchievementFilter(val label: Int, val icon: ImageVector) {
    ALL(R.string.achievements_filter_all, Icons.Outlined.GridView),
    UNLOCKED(R.string.achievements_filter_unlocked, Icons.Filled.Check),
    LOCKED(R.string.achievements_filter_locked, Icons.Outlined.Lock),
}

/** All the achievements of a game for the account: the unlocked ones first, then the ones left, in the language of the player. */
@Composable
fun AchievementsScreen(onBack: () -> Unit, viewModel: AchievementsViewModel = hiltViewModel()) {
    val list by viewModel.list.collectAsStateWithLifecycle()
    val gameName by viewModel.gameName.collectAsStateWithLifecycle()
    AchievementsContent(list, gameName, onBack)
}

@Composable
internal fun AchievementsContent(shown: AchievementList?, gameName: String, onBack: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf(AchievementFilter.ALL) }
    SubPage(stringResource(R.string.achievements_title), gameName, onBack, mark = { MarkTile(Icons.Outlined.EmojiEvents) }) {
        when {
            shown == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            shown.items.isEmpty() -> EmptyState(stringResource(R.string.achievements_empty))
            else -> BoxWithConstraints(Modifier.weight(1f)) {
                val columns = if (maxWidth >= TWO_COLUMNS_FROM) 2 else 1
                val items = shown.ordered().filter { filter == AchievementFilter.ALL || it.unlocked == (filter == AchievementFilter.UNLOCKED) }
                // As many columns as the window has room for; the bottom margin matches the top one.
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = Dimens.PageBottom),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) { UnlockedCard(shown) }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionTabs(
                            AchievementFilter.entries.map { SectionTab(stringResource(it.label), it.icon) },
                            filter.ordinal,
                            { filter = AchievementFilter.entries[it] },
                            Modifier.padding(vertical = 6.dp),
                        )
                    }
                    items(items, key = { it.name }) { achievement ->
                        // Focusable so that a gamepad scrolls the list.
                        var card = Modifier.focusRing(Shapes.Row).focusable().glass(Shapes.Row)
                        if (achievement.unlocked) card = card.background(AchievementGold.copy(alpha = 0.08f), Shapes.Row).border(1.dp, AchievementGold.copy(alpha = 0.6f), Shapes.Row)
                        else card = card.alpha(0.75f)
                        AchievementRow(shown.appId, achievement, iconSize = 54.dp, modifier = card.heightIn(min = 80.dp).padding(horizontal = 12.dp, vertical = 12.dp), listed = true)
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { Text(stringResource(R.string.achievements_source), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/** How many are unlocked: a ring with the share, the count and a bar. */
@Composable
private fun UnlockedCard(list: AchievementList) {
    val fraction = if (list.total == 0) 0f else list.unlockedCount.toFloat() / list.total
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().glass(Shapes.Card).padding(22.dp),
        horizontalArrangement = Arrangement.spacedBy(23.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(90.dp), Alignment.Center) {
            CircularProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxSize(),
                color = accent,
                strokeWidth = 6.dp,
                trackColor = Color.White.copy(alpha = 0.16f),
                gapSize = 0.dp,
            )
            Text("${(fraction * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.achievements_unlocked_label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.achievements_count, list.unlockedCount, list.total), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold))
            AchievementsProgress(list, Modifier.padding(top = 4.dp))
        }
    }
}
