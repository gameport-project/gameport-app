package app.gameport.feature.library

import app.gameport.core.designsystem.layout.coverWidthFor
import app.gameport.core.designsystem.component.coverRing
import app.gameport.core.designsystem.component.COVER_CORNER
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import app.gameport.core.designsystem.component.durationText
import app.gameport.core.designsystem.theme.AchievementGold
import android.icu.util.ULocale
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.CircularProgressIndicator
import app.gameport.core.designsystem.component.AttentionBadge
import app.gameport.core.designsystem.component.CompatMark
import app.gameport.core.designsystem.component.QuestionBadge
import app.gameport.core.designsystem.component.timeAgo
import app.gameport.core.model.CompatLevel
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CoverState
import app.gameport.core.designsystem.component.CoverStateMark
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.Art
import app.gameport.core.model.Game
import app.gameport.core.model.SteamImages

/**
 * The game to resume, on a wide card as tall as the covers beside it: the header picture, at its own proportions where the window is wide enough, the marks of
 * the game and a button that starts it. [playedAt] is when it was last started here, null for a game installed but never played.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LastPlayedCard(
    game: Game,
    state: LibraryUiState.Content,
    playedAt: Long?,
    info: ResumeInfo,
    maxWidth: Dp,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onMenu: () -> Unit,
    onHighlight: () -> Unit,
) {
    val display = state.appearance
    // As tall as a cover even where the window is too narrow for the whole header picture, which then loses its sides.
    val height = coverWidthFor(display.coverSize.dp) * COVER_HEIGHT_PER_WIDTH
    val width = min(height * HEADER_RATIO, maxWidth)
    val shape = RoundedCornerShape(COVER_CORNER)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    LaunchedEffect(hovered) { if (hovered) onHighlight() }
    Column(Modifier.width(width).onFocusChanged { if (it.hasFocus) onHighlight() }) {
        Box(Modifier.fillMaxWidth().height(height)) {
            Box(
                Modifier
                    .matchParentSize()
                    .coverRing()
                    .clip(shape)
                    .hoverable(source)
                    .combinedClickable(onClick = onOpen, onLongClick = onMenu),
            ) {
                // The old file name of the header comes first among the fallbacks: the hero, wider, would be cut.
                GameImage(art = Art(game.headerUrl, listOf(SteamImages.asset(game.appId, "header.jpg")) + game.heroFallbacks), contentDescription = null, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xD9000000))))
                if (playedAt != null) LastPlayedLabel(playedAt, Modifier.align(Alignment.TopStart).padding(10.dp))
                Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusMarks(
                        needsAttention = game.appId in state.attention && game.appId !in state.patchToApply,
                        hasQuestion = game.appId in state.questions,
                        isUpdating = game.appId in state.updating,
                    )
                    // What keeps it from playing well, in the same words as on the covers; installed is what the card is for.
                    coverState(game.appId, state).takeIf { it != CoverState.Installed && it != CoverState.NotInstalled }?.let { CoverStateMark(it) }
                    LikingMarks(game.appId in state.favoriteIds, state.compat[game.appId])
                }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = PLAY_SIZE + 28.dp, bottom = 12.dp)) {
                    Text(game.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    ResumeFacts(info)
                }
            }
            // Beside the card and not inside it, so a gamepad reaches it.
            CircleButton(
                Icons.Filled.PlayArrow,
                stringResource(R.string.library_play),
                onClick = onPlay,
                modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
                kind = ButtonKind.PRIMARY,
                size = PLAY_SIZE,
            )
        }
    }
}

@Composable
private fun LastPlayedLabel(playedAt: Long, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val ago = remember(playedAt, locale) { timeAgo(playedAt, System.currentTimeMillis(), ULocale.forLocale(locale)) }
    Row(
        modifier.clip(Shapes.Pill).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(OkGreen))
        Text(stringResource(R.string.library_last_played, ago), style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
    }
}

/** Under the name: the time played, the last save and the achievements, with how far those have come. Only what is known is said. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResumeFacts(info: ResumeInfo) {
    val locale = LocalConfiguration.current.locales[0]
    if (info.playedMinutes <= 0 && info.savedAt == null && info.achievements == 0) return
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (info.playedMinutes > 0) ResumeFact(Icons.Outlined.Schedule, stringResource(R.string.library_resume_played, durationText(info.playedMinutes)))
        info.savedAt?.let { saved ->
            val ago = remember(saved, locale) { timeAgo(saved, System.currentTimeMillis(), ULocale.forLocale(locale)) }
            ResumeFact(Icons.Outlined.Save, stringResource(R.string.library_resume_saved, ago))
        }
        if (info.achievements > 0) ResumeFact(Icons.Outlined.EmojiEvents, "${info.unlocked} / ${info.achievements}", AchievementGold)
    }
    if (info.achievements > 0) {
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxWidth(info.unlocked.toFloat() / info.achievements).fillMaxHeight().background(AchievementGold))
        }
    }
}

@Composable
private fun ResumeFact(icon: ImageVector, text: String, tint: Color = Color.White) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

/** The heart of a favourite and what the players say of the game. */
@Composable
private fun LikingMarks(favorite: Boolean, compat: CompatLevel?, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        compat?.let { CompatMark(it, size = 18.dp, words = stringResource(cardWords(it))) }
        if (favorite) Icon(Icons.Filled.Favorite, contentDescription = null, tint = FavoriteRed, modifier = Modifier.size(18.dp))
    }
}

/** Small, so they do not hide the artwork: orange "!" for what needs attention, blue "?" for a question, green for an update going on. */
@Composable
private fun StatusMarks(needsAttention: Boolean, hasQuestion: Boolean, isUpdating: Boolean, modifier: Modifier = Modifier) {
    if (!needsAttention && !hasQuestion && !isUpdating) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (needsAttention) AttentionBadge(size = 18.dp)
        if (hasQuestion) QuestionBadge(size = 18.dp)
        if (isUpdating) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = OkGreen)
    }
}

/** What the mark of a verdict says to who cannot see it: the verdict, on this device. */
private fun cardWords(level: CompatLevel): Int = when (level) {
    CompatLevel.WORKS -> R.string.card_works
    CompatLevel.OFFLINE_ONLY -> R.string.card_offline_only
    CompatLevel.MIXED -> R.string.card_mixed
    CompatLevel.FAILS -> R.string.card_fails
}

/** The one thing the card says of where the game stands: a download first, then what keeps it from playing well, then whether it is here. */
private fun coverState(appId: Int, state: LibraryUiState.Content): CoverState = when {
    appId in state.incompatibleIds -> CoverState.Incompatible
    state.downloading[appId] != null -> CoverState.Downloading(state.downloading.getValue(appId))
    // An update comes first: it patches the game again.
    appId in state.updatable -> CoverState.Update
    appId in state.patchToApply -> CoverState.Patch
    appId in state.installedIds -> CoverState.Installed
    else -> CoverState.NotInstalled
}

/** The red of a starred game's heart. */
private val FavoriteRed = Color(0xFFE53935)

private const val COVER_HEIGHT_PER_WIDTH = 1.5f

/** The proportions of the header picture Steam publishes (460 by 215). */
private const val HEADER_RATIO = 460f / 215f
private val PLAY_SIZE = 54.dp
