package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.ui.text.font.FontWeight
import app.gameport.core.designsystem.component.SectionHeader
import app.gameport.core.designsystem.component.SectionLink
import app.gameport.core.designsystem.theme.AchievementGold
import app.gameport.core.designsystem.theme.GlassBorderStrong
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GameImage
import app.gameport.core.designsystem.theme.glass
import app.gameport.core.model.Achievement
import app.gameport.core.model.AchievementArtwork
import app.gameport.core.model.AchievementList
import java.text.DateFormat
import kotlinx.coroutines.delay
import java.util.Date

/** How many of the latest unlocked achievements the game page shows. */
private const val PREVIEW_COUNT = 3

/** The width of a closed achievement that keeps its name, as a share of the line. */
private const val CLOSED_SHARE = 0.25f

/** From this width the strip has its full-size pictures. */
private val STRIP_WIDE_WIDTH = 900.dp

/** The height of an achievement of the strip, whatever is open: the text is kept to one line for the name and one for what it asks. */
private val STRIP_ITEM_HEIGHT = 82.dp

/** How long a picture must be pointed at or focused before it opens. */
private const val OPEN_DELAY_MS = 100L

/** Under this width the pictures of the strip are smaller, to leave room for the words of the open one. */
private val STRIP_COMPACT_WIDTH = 480.dp

/** The game page's glance at the achievements: how many are unlocked and the latest ones, with a way to the full list. */
@Composable
fun AchievementsSection(list: AchievementList, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val recent = list.recent(PREVIEW_COUNT)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            stringResource(R.string.achievements_title),
            icon = Icons.Outlined.EmojiEvents,
            color = AchievementGold,
            count = stringResource(R.string.achievements_count, list.unlockedCount, list.total),
            progress = if (list.total == 0) 0f else list.unlockedCount.toFloat() / list.total,
        ) {
            SectionLink(stringResource(R.string.achievements_see_all), onOpen, color = AchievementGold)
        }
        if (recent.isEmpty()) {
            Text(stringResource(R.string.achievements_none_yet), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LatestStrip(list.appId, recent)
        }
    }
}

/**
 * The latest unlocked achievements on one line, in order. One is open, filling what the others leave, with its name, what it asks for
 * and its date; the others are only their picture. Pointing at a picture (a controller ray or a mouse) or moving the focus to it (a gamepad)
 * opens that one and closes the one that was open, the widths easing from one to the other. The open one has a thin gold border.
 */
@Composable
private fun LatestStrip(appId: Int, items: List<Achievement>) {
    var open by remember(items) { mutableIntStateOf(0) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < STRIP_COMPACT_WIDTH
        val gap = if (compact) 8.dp else 10.dp
        // A narrow line such as a headset's has smaller pictures, so the names keep their words whole.
        val small = compact || maxWidth < STRIP_WIDE_WIDTH
        val picture = if (small) 48.dp else 58.dp
        val inset = if (small) 10.dp else 12.dp
        // With room, a closed one keeps its name beside its picture.
        val named = !compact
        val closed = if (named) (maxWidth - gap * (items.size - 1)) * CLOSED_SHARE else picture + inset * 2
        val openWidth = maxWidth - (closed + gap) * (items.size - 1)
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            items.forEachIndexed { index, achievement ->
                val width by animateDpAsState(if (index == open) openWidth else closed, tween(240), label = "achievement width")
                StripItem(appId, achievement, picture, inset, named, isOpen = index == open, onOpen = { open = index }, modifier = Modifier.width(width).height(STRIP_ITEM_HEIGHT))
            }
        }
    }
}

@Composable
private fun StripItem(appId: Int, achievement: Achievement, picture: Dp, inset: Dp, named: Boolean, isOpen: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val selected = focused || hovered
    // Opens once the picture has been pointed at or focused for a moment, so crossing the line does not make everything unfold; a click opens it at once.
    LaunchedEffect(selected) {
        if (selected) {
            delay(OPEN_DELAY_MS)
            onOpen()
        }
    }
    val shape = RoundedCornerShape(16.dp)
    val border by animateColorAsState(
        when {
            isOpen -> AchievementGold.copy(alpha = 0.6f)
            selected -> GlassBorderStrong
            else -> Color.Transparent
        },
        tween(150),
        label = "achievement border",
    )
    Row(
        modifier
            .glass(shape)
            .border(1.dp, border, shape)
            .hoverable(source)
            // Clickable also makes it reachable by a gamepad; the picture alone has no label, so the name is given for screen readers.
            .clickable(interactionSource = source, indication = null, onClick = onOpen)
            .semantics { contentDescription = achievement.title }
            .padding(start = inset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AchievementIcon(appId, achievement, picture)
        if (named && !isOpen) {
            Text(achievement.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        }
        AnimatedVisibility(
            visible = isOpen,
            modifier = Modifier.weight(1f),
            enter = fadeIn(tween(200, delayMillis = 90)),
            exit = fadeOut(tween(80)),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(achievement.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (achievement.description.isNotEmpty()) {
                    Text(achievement.description, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (achievement.unlockedAt > 0) {
                    Text(
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(achievement.unlockedAt * 1000L)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AchievementsProgress(list: AchievementList, modifier: Modifier = Modifier) {
    val fraction = if (list.total == 0) 0f else list.unlockedCount.toFloat() / list.total
    Box(modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))) {
        Box(Modifier.fillMaxWidth(fraction).height(9.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary))
    }
}

/** One achievement: its picture (in colour when unlocked, grey when not), its name and what it asks for, and when it was unlocked. */
@Composable
internal fun AchievementRow(appId: Int, achievement: Achievement, iconSize: Dp, modifier: Modifier = Modifier, listed: Boolean = false) {
    val concealed = achievement.hidden && !achievement.unlocked
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        AchievementIcon(appId, achievement, iconSize, listed)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(achievement.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            val description = if (concealed) stringResource(R.string.achievements_hidden) else achievement.description
            if (description.isNotEmpty()) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        val state = if (!achievement.unlocked) stringResource(R.string.achievements_locked).takeIf { listed }
        else achievement.unlockedAt.takeIf { it > 0 }?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it * 1000L)) }
        if (state != null) Text(state, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AchievementIcon(appId: Int, achievement: Achievement, size: Dp, listed: Boolean = false) {
    val shape = RoundedCornerShape(10.dp)
    val file = if (achievement.unlocked) achievement.icon else achievement.iconGray ?: achievement.icon
    val urls = AchievementArtwork.urls(appId, file)
    if (urls.isEmpty() && listed) {
        // In the list a picture that is missing is a gold trophy once unlocked, a lock before.
        val fill = if (achievement.unlocked) Brush.linearGradient(listOf(Color(0xFFFFE08A), Color(0xFFC98E0B))) else SolidColor(Color.White.copy(alpha = 0.08f))
        Box(Modifier.size(size).clip(shape).background(fill), contentAlignment = Alignment.Center) {
            Icon(if (achievement.unlocked) Icons.Outlined.EmojiEvents else Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(size / 2), tint = if (achievement.unlocked) Color(0xFF2A1D00) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else if (urls.isEmpty()) {
        val tint = if (achievement.unlocked) AchievementGold else MaterialTheme.colorScheme.onSurfaceVariant
        Box(Modifier.size(size).clip(shape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(size / 3), tint = tint)
        }
    } else {
        GameImage(
            art = app.gameport.core.model.Art.of(urls),
            contentDescription = null,
            modifier = Modifier.size(size).clip(shape).alpha(if (achievement.unlocked) 1f else 0.75f),
        )
    }
}
