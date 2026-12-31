package app.gameport.core.designsystem.component

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.model.CompatLevel

/** The colour, the mark and the words of a verdict. */
fun mark(level: CompatLevel): Triple<Color, Glyph, Int> = when (level) {
    CompatLevel.WORKS -> Triple(Color(0xFF66BB6A), Glyph.CHECK, R.string.compat_level_works)
    CompatLevel.OFFLINE_ONLY -> Triple(Color(0xFFFFB74D), Glyph.NO_NETWORK, R.string.compat_level_offline_only)
    CompatLevel.MIXED -> Triple(Color(0xFFFFB74D), Glyph.EXCLAMATION, R.string.compat_level_mixed)
    CompatLevel.FAILS -> Triple(Color(0xFFE57373), Glyph.CROSS, R.string.compat_level_fails)
}

@Composable
fun deviceName(kind: String, mine: Boolean = false): String = if ((kind == "samsung" || kind == "other") && mine) app.gameport.core.model.DeviceNames.of(android.os.Build.MANUFACTURER, android.os.Build.MODEL) else stringResource(
    when (kind) {
        "quest" -> R.string.compat_device_quest
        "pico" -> R.string.compat_device_pico
        "samsung" -> R.string.compat_device_samsung
        "phone" -> R.string.compat_device_phone
        "tablet" -> R.string.compat_device_tablet
        else -> R.string.compat_device_other
    },
)

/** The label of the game's page: the verdict for this kind of device, in colour, with its mark before the words. */
@Composable
fun VerdictChip(level: CompatLevel, deviceKind: String, small: Boolean = false, modifier: Modifier = Modifier, words: String? = null) {
    val device = deviceName(deviceKind, mine = true)
    val (colour, glyph, _) = mark(level)
    val label = words ?: stringResource(
        when (level) {
            CompatLevel.WORKS -> R.string.compat_chip_works
            CompatLevel.OFFLINE_ONLY -> R.string.compat_chip_offline_only
            CompatLevel.MIXED -> R.string.compat_chip_mixed
            CompatLevel.FAILS -> R.string.compat_chip_fails
        },
        device,
    )
    val style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge
    val capitals = with(LocalDensity.current) { (style.fontSize * CAPITAL_HEIGHT).toDp() }
    GlassChip(
        label,
        modifier = modifier,
        accent = colour,
        leading = { CompatGlyph(glyph, colour, capitals) },
        textStyle = style,
        verticalPadding = if (small) 2.dp else 6.dp,
        horizontalPadding = if (small) 9.dp else 12.dp,
        solid = small,
    )
}

/** The height of a capital letter, as a share of the size of the font. */
const val CAPITAL_HEIGHT = 0.72f

/** The verdict reduced to its mark, as the home shows it on a cover: the glyph in a tinted circle. */
@Composable
fun CompatMark(level: CompatLevel, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, words: String? = null) {
    val (colour, glyph, label) = mark(level)
    val description = words ?: stringResource(label)
    androidx.compose.foundation.layout.Box(
        modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(colour.copy(alpha = 0.22f))
            .border(1.dp, colour.copy(alpha = 0.65f), androidx.compose.foundation.shape.CircleShape)
            .semantics { contentDescription = description },
    ) {
        CompatGlyph(glyph, colour, height = size * (if (glyph == Glyph.NO_NETWORK) 0.5f else 0.46f), modifier = Modifier.align(Alignment.Center))
    }
}

/**
 * The verdict as a mark that unfolds: a small round mark with its glyph, and, while [expanded], the words beside it. It is one shape with one border all the
 * time, so nothing jumps: the shape only grows from a circle to a pill, from where it is anchored, sideways, its height unchanged.
 */
@Composable
fun CompatBadge(level: CompatLevel, deviceKind: String, expanded: Boolean, modifier: Modifier = Modifier) {
    val (colour, glyph, words) = mark(level)
    // The words of the verdict alone: the device is the one in hand, and one short line keeps the height still, so the badge only glides to the left.
    val label = stringResource(words)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(BADGE_SIZE / 2)
    Row(
        modifier
            .animateContentSize(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.55f))
            .background(colour.copy(alpha = 0.22f))
            .border(1.dp, colour.copy(alpha = 0.65f), shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(BADGE_SIZE)) {
            CompatGlyph(glyph, colour, height = BADGE_SIZE * (if (glyph == Glyph.NO_NETWORK) 0.5f else 0.46f), modifier = Modifier.align(Alignment.Center))
        }
        if (expanded) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(end = 10.dp),
            )
        }
    }
}

private val BADGE_SIZE = 20.dp
