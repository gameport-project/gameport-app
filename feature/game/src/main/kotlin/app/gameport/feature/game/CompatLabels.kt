package app.gameport.feature.game

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.icon.CompatGlyph
import app.gameport.core.designsystem.icon.Glyph
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.HideRed
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.model.Compat
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.CompatScope
import app.gameport.core.model.DeviceNames
import app.gameport.core.model.IncompatibleReason

/** The height of a capital letter, as a share of the size of the font. */
private const val CAPITAL_HEIGHT = 0.72f

/** The label of what is known about the game, in colour. */
@Composable
internal fun CompatChips(compat: Compat?, incompatible: IncompatibleReason?, onClick: () -> Unit) {
    when {
        // A game known not to run says so, whatever the players said.
        incompatible != null -> CompatChip(stringResource(R.string.game_compat_incompatible), HideRed, Glyph.CROSS, onClick)
        compat != null -> {
            val label = compatChipLabel(compat)
            when (compat.level) {
                CompatLevel.WORKS -> CompatChip(label, OkGreen, Glyph.CHECK, onClick)
                CompatLevel.OFFLINE_ONLY -> CompatChip(label, CompatOrange, Glyph.NO_NETWORK, onClick)
                CompatLevel.MIXED -> CompatChip(label, CompatOrange, Glyph.EXCLAMATION, onClick)
                CompatLevel.FAILS -> CompatChip(label, HideRed, Glyph.CROSS, onClick)
            }
        }
    }
}

/** A label of what is known about the game: its colour, and before the words the mark of the same colour, as tall as the capitals of the text. Touching it opens the details. */
@Composable
private fun CompatChip(label: String, colour: Color, glyph: Glyph, onClick: () -> Unit) {
    val capitals = with(LocalDensity.current) { (MaterialTheme.typography.labelLarge.fontSize * CAPITAL_HEIGHT).toDp() }
    GlassChip(
        label,
        onClick = onClick,
        accent = colour,
        outlined = true,
        leading = { CompatGlyph(glyph, colour, capitals) },
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(16.dp)) },
    )
}

/** What a verdict is about, in words: the exact model, the kind of device, or every device that was tried. */
@Composable
internal fun compatSubject(compat: Compat): String = if (compat.scope == CompatScope.ALL && compat.kinds.isNotEmpty()) {
    // Only some kinds of device answered: they are named, never "all devices".
    compat.kinds.map { deviceName(it) }.joinToString(", ")
} else when (compat.scope) {
    CompatScope.MODEL -> compat.name ?: deviceName(compat.device, mine = true)
    CompatScope.KIND -> deviceName(compat.device, mine = true)
    CompatScope.ALL -> stringResource(R.string.game_compat_subject_all)
}

/** The words of the verdict's label: "Works on Quest 3", "Works on Quest", or, when no one narrower said anything, "Works, all devices". */
@Composable
internal fun compatChipLabel(compat: Compat): String {
    val all = compat.scope == CompatScope.ALL && compat.kinds.isEmpty()
    val subject = compatSubject(compat)
    return when (compat.level) {
        CompatLevel.WORKS -> if (all) stringResource(R.string.game_compat_works_all) else stringResource(R.string.game_compat_works, subject)
        CompatLevel.OFFLINE_ONLY -> if (all) stringResource(R.string.game_compat_offline_only_all) else stringResource(R.string.game_compat_offline_only, subject)
        CompatLevel.MIXED -> if (all) stringResource(R.string.game_compat_mixed_all) else stringResource(R.string.game_compat_mixed, subject)
        CompatLevel.FAILS -> if (all) stringResource(R.string.game_compat_fails_all) else stringResource(R.string.game_compat_fails, subject)
    }
}

/** The kind of device as it is written, in the words of the player's language. */
@Composable
private fun deviceName(kind: String, mine: Boolean = false): String = if ((kind == "samsung" || kind == "other") && mine) DeviceNames.of(android.os.Build.MANUFACTURER, android.os.Build.MODEL) else stringResource(
    when (kind) {
        "quest" -> R.string.game_device_quest
        "pico" -> R.string.game_device_pico
        "samsung" -> R.string.game_device_samsung
        "phone" -> R.string.game_device_phone
        "tablet" -> R.string.game_device_tablet
        else -> R.string.game_device_other
    },
)
