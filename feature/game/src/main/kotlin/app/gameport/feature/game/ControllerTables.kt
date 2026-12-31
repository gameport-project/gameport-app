package app.gameport.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.CollapsibleCard
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.theme.GlassBorder
import app.gameport.core.designsystem.theme.GlassFill
import app.gameport.core.designsystem.theme.LocalBackdropColors
import app.gameport.core.designsystem.theme.NotificationOrange
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.model.ControlRef
import app.gameport.core.model.ControllerMapping
import app.gameport.core.model.Hand

internal val KEY_LINKED = OkGreen
internal val KEY_UNLINKED = NotificationOrange

/** A colour dot and its meaning, under the panels. */
@Composable
internal fun KeyLegend(color: Color, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Second proposal for the table of the game, under the first: dense round keys (a stick, letters, arrows, short words) with a ring that says whether the control goes to a button of this
 * device, many to a line. Hovering or touching one opens the card with the button it goes to, the arrow drawn large.
 */
@Composable
internal fun GameTableCompact(mapping: ControllerMapping) {
    val translated = mapping.translated && mapping.detected.isNotEmpty()
    val controls = (if (translated) mapping.detected else mapping.tableControls).filter { it.group != "thumbrest" }
    if (controls.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    CollapsibleCard(stringResource(R.string.controllers_game_table_b_title), open, { open = !open }, icon = Icons.Filled.SportsEsports) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val hands = listOf(Hand.LEFT, Hand.RIGHT).map { hand ->
                        hand to controls.filter { it.hand == hand }.sortedBy { ORDER.indexOf(it.group).let { i -> if (i < 0) ORDER.size else i } }
                    }.filter { it.second.isNotEmpty() }
                    val panel: @Composable (Hand, List<ControlRef>, Modifier) -> Unit = { hand, ofHand, modifier ->
                        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(if (hand == Hand.LEFT) R.string.controllers_left else R.string.controllers_right), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ofHand.forEach { source -> CompactKey(source, if (translated) mapping.targetsFor(source) else null) }
                            }
                        }
                    }
                    if (maxWidth >= 560.dp && hands.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { hands.forEach { (hand, ofHand) -> panel(hand, ofHand, Modifier.weight(1f)) } }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { hands.forEach { (hand, ofHand) -> panel(hand, ofHand, Modifier.fillMaxWidth()) } }
                    }
                }
                if (translated) Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    KeyLegend(KEY_LINKED, stringResource(R.string.controllers_game_table_linked))
                    KeyLegend(KEY_UNLINKED, stringResource(R.string.controllers_game_table_unlinked))
                }
            }
    }
}

/** What a compact key shows: an icon for the menu and the pad's directions, the letter of a face button, a short word for the rest. */
@Composable
private fun CompactKeySymbol(group: String, color: Color) {
    val icon: androidx.compose.ui.graphics.vector.ImageVector? = when (group) {
        "menu" -> Icons.Filled.Menu
        "dpad_up" -> Icons.Filled.ArrowUpward
        "dpad_down" -> Icons.Filled.ArrowDownward
        "dpad_left" -> Icons.AutoMirrored.Filled.ArrowBack
        "dpad_right" -> Icons.AutoMirrored.Filled.ArrowForward
        else -> null
    }
    if (icon != null) Icon(icon, contentDescription = controlLabel(group), tint = color, modifier = Modifier.size(24.dp))
    else Text(
        when (group) {
            "a", "b", "x", "y" -> group.uppercase()
            "thumbstick" -> stringResource(R.string.controllers_key_stick)
            "view" -> stringResource(R.string.controllers_key_view)
            "trigger" -> stringResource(R.string.controllers_key_trigger)
            "squeeze" -> stringResource(R.string.controllers_key_squeeze)
            "bumper", "shoulder" -> stringResource(R.string.controllers_key_bumper)
            else -> controlLabel(group).take(4)
        },
        style = MaterialTheme.typography.titleSmall,
        color = color,
        maxLines = 1,
    )
}

/** A compact key: a round key of one size for all, its symbol, a ring green when linked and orange when linked to nothing; the card with its destination opens on hover or touch. */
@Composable
internal fun CompactKey(source: ControlRef, targets: List<ControlRef>?, keySize: androidx.compose.ui.unit.Dp = 52.dp) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var pinned by remember { mutableStateOf(false) }
    val state = when {
        targets == null -> Color.White.copy(alpha = 0.55f)
        targets.isEmpty() -> KEY_UNLINKED
        else -> KEY_LINKED
    }
    val shape = if (source.group.startsWith("dpad") || source.group in listOf("trigger", "bumper", "shoulder", "squeeze")) RoundedCornerShape(14.dp) else CircleShape
    Box {
        Box(
            Modifier
                .size(keySize)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(2.dp, state, shape)
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null) { pinned = !pinned },
            contentAlignment = Alignment.Center,
        ) { CompactKeySymbol(source.group, Color.White) }
        if ((hovered || pinned) && targets != null) KeyCard(source, targets) { pinned = false }
    }
}

/** The card that opens under a key: its name, then an arrow drawn large and the buttons of this device it goes to (or that it goes nowhere). */
@Composable
private fun KeyCard(source: ControlRef, targets: List<ControlRef>, onDismiss: () -> Unit) {
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val colors = LocalBackdropColors.current.toList()
    androidx.compose.ui.window.Popup(
        popupPositionProvider = remember(gap) {
            object : androidx.compose.ui.window.PopupPositionProvider {
                override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize) =
                    androidx.compose.ui.unit.IntOffset(
                        (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                        anchorBounds.bottom + gap,
                    )
            }
        },
        onDismissRequest = onDismiss,
    ) {
        val card = RoundedCornerShape(14.dp)
        Row(
            Modifier.background(Brush.linearGradient(colors), card).background(GlassFill, card).border(1.dp, GlassBorder, card).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassChip(label = controlLabel(source.group), contentColor = Color.White)
            if (targets.isEmpty()) {
                Icon(Icons.Filled.LinkOff, contentDescription = null, tint = KEY_UNLINKED, modifier = Modifier.size(22.dp))
                Text(stringResource(R.string.controllers_game_table_goes_nowhere), style = MaterialTheme.typography.bodySmall, color = KEY_UNLINKED)
            } else {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = KEY_LINKED, modifier = Modifier.size(28.dp))
                targets.forEach { GlassChip(label = targetLabel(it), contentColor = Color.White) }
            }
        }
    }
}
