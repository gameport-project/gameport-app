package app.gameport.feature.settings

import app.gameport.core.designsystem.theme.InkOnLight
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import app.gameport.core.designsystem.component.GlassSlider
import app.gameport.core.designsystem.theme.GlassBorderStrong
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GlassDropdown
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.AccentPresets
import app.gameport.core.model.BackdropPresets
import app.gameport.core.model.DisplaySettings
import app.gameport.core.model.LookProfile

internal typealias Change = ((DisplaySettings) -> DisplaySettings) -> Unit

/** The look, the same block in the quick personalisation and in the settings: the profile, the glass, the accent colour and the background. Each change shows at once. */
@Composable
internal fun LookControls(display: DisplaySettings, onChange: Change, modifier: Modifier = Modifier, explain: Boolean = false) {
    Column(modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProfileControls(display, onChange)
        LookLabel(stringResource(R.string.look_glass))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassSlider(display.glassTransparency, { value -> onChange { it.copy(glassTransparency = value) } }, Modifier.weight(1f).height(26.dp))
            Text(stringResource(R.string.settings_percent, display.glassTransparency), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
        LookLabel(stringResource(R.string.settings_accent))
        if (explain) LookHint(stringResource(R.string.settings_accent_description))
        AccentChoices(display, onChange)
        LookLabel(stringResource(R.string.look_background))
        if (explain) LookHint(stringResource(R.string.settings_gradient_description))
        BackgroundChoices(display, onChange)
    }
}

@Composable
private fun profileName(name: String): String = when (name) {
    LookProfile.DEFAULT -> stringResource(R.string.look_profile_default)
    LookProfile.CLEAR_GLASS -> stringResource(R.string.look_profile_clear)
    LookProfile.NIGHT -> stringResource(R.string.look_profile_night)
    else -> name
}

/** One list to pick a look, a name to keep the present one under, and the way to delete the chosen one. */
@Composable
private fun ProfileControls(display: DisplaySettings, onChange: Change) {
    val all = listOf(LookProfile.default) + display.profiles
    val current = all.firstOrNull { it.name == display.profile } ?: LookProfile.default
    val own = current.name != LookProfile.DEFAULT
    var name by remember(current.name) { mutableStateOf("") }
    val shownName = profileName(current.name)
    // A new name makes a new profile; with none typed, the chosen one is saved over. The default look is never saved over.
    val target = LookProfile.clean(name).ifEmpty { if (own) current.name else "" }
    val savable = target.isNotEmpty() && target != LookProfile.DEFAULT && !target.equals(stringResource(R.string.look_profile_default), ignoreCase = true)
    LookLabel(stringResource(R.string.look_profile))
    GlassDropdown(
        options = all.map { it.name },
        selected = current.name,
        optionLabel = { profileName(it) },
        onSelect = { picked -> all.firstOrNull { it.name == picked }?.let { profile -> onChange(profile::applyTo) } },
        modifier = Modifier.fillMaxWidth().height(LOOK_PICK),
        fill = true,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        NameField(name, { name = it }, if (own) shownName else stringResource(R.string.look_name), Modifier.weight(1f))
        PillButton(stringResource(R.string.look_save), Icons.Outlined.Save, {
            onChange { settings ->
                val saved = LookProfile.of(target, settings)
                val kept = if (settings.profiles.any { it.name == saved.name }) settings.profiles.map { if (it.name == saved.name) saved else it } else settings.profiles + saved
                settings.copy(profile = saved.name, profiles = kept)
            }
            name = ""
        }, enabled = savable, height = LOOK_FIELD)
    }
    if (own) {
        PillButton(stringResource(R.string.look_delete), Icons.Outlined.Delete, {
            onChange { settings -> LookProfile.default.applyTo(settings.copy(profiles = settings.profiles.filter { it.name != current.name })) }
        }, Modifier.fillMaxWidth(), ButtonKind.DESTRUCTIVE)
    }
}

/** A pill to type a name in, as tall as the button beside it. */
@Composable
private fun NameField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.height(LOOK_FIELD).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.06f)).border(1.dp, GlassBorderStrong, Shapes.Pill),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
        cursorBrush = SolidColor(Color.White),
        decorationBox = { field ->
            Box(Modifier.padding(horizontal = 16.dp), Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
                field()
            }
        },
    )
}

@Composable
private fun LookLabel(label: String) = Text(label, style = MaterialTheme.typography.labelMedium)

/** What a choice changes: said on the settings page, where there is room, not in the quick window. */
@Composable
private fun LookHint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentChoices(display: DisplaySettings, onChange: Change) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) AccentPickerDialog(display.accent, R.string.settings_accent_picker_title, onDismiss = { picking = false }) { picked -> picking = false; onChange { it.copy(accent = picked) } }
    val custom = display.accent !in AccentPresets.colors
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AccentPresets.colors.forEach { argb ->
            Swatch(SolidColor(Color(argb)), selected = argb == display.accent) { onChange { it.copy(accent = argb) } }
        }
        // The player's own colour: a pipette in a rainbow ring, so it is never taken for one of the offered ones, filled with that colour once one is picked.
        Swatch(
            if (custom) SolidColor(Color(display.accent)) else Brush.sweepGradient(RAINBOW),
            selected = custom,
            label = stringResource(R.string.look_custom_accent),
            ring = Brush.sweepGradient(RAINBOW),
            mark = if (custom && Color(display.accent).luminance() > 0.5f) InkOnLight else Color.White,
        ) { picking = true }
    }
}

/** "Transparent", where the artwork shows through, or one of the gradients; a gradient of the player's own is made with its two ends. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundChoices(display: DisplaySettings, onChange: Change) {
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    when (picking) {
        START -> AccentPickerDialog(display.gradientStart, R.string.settings_gradient_start, minBrightness = 0f, onDismiss = { picking = null }) { picked -> picking = null; onChange { it.copy(gradientStart = picked) } }
        END -> AccentPickerDialog(display.gradientEnd, R.string.settings_gradient_end, minBrightness = 0f, onDismiss = { picking = null }) { picked -> picking = null; onChange { it.copy(gradientEnd = picked) } }
    }
    PillButton(stringResource(R.string.look_transparent), null, { onChange { it.copy(backdrop = true) } }, kind = if (display.backdrop) ButtonKind.PRIMARY else ButtonKind.SECONDARY, height = LOOK_FIELD)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BackdropPresets.pairs.forEach { (start, end) ->
            val selected = !display.backdrop && start == display.gradientStart && end == display.gradientEnd
            Swatch(Brush.linearGradient(listOf(Color(start), Color(end))), selected) { onChange { it.copy(backdrop = false, gradientStart = start, gradientEnd = end) } }
        }
    }
    if (!display.backdrop) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_gradient_start))
            Swatch(SolidColor(Color(display.gradientStart)), selected = false) { picking = START }
            Text(stringResource(R.string.settings_gradient_end))
            Swatch(SolidColor(Color(display.gradientEnd)), selected = false) { picking = END }
        }
    }
}

@Composable
private fun Swatch(fill: Brush, selected: Boolean, label: String? = null, ring: Brush? = null, mark: Color? = null, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            // The chosen one stands out by its size as well as its ring, which a white swatch would hide.
            .scale(if (selected) 1.14f else 1f)
            .focusRing(CircleShape)
            .clip(CircleShape)
            .background(fill)
            .then(if (ring != null) Modifier.border(6.dp, ring, CircleShape) else Modifier)
            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.3f), CircleShape)
            .clickable(onClick = onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (mark != null) Icon(Icons.Filled.Colorize, contentDescription = null, tint = mark, modifier = Modifier.size(16.dp))
    }
}

private val RAINBOW = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
private val LOOK_PICK = 40.dp
private val LOOK_FIELD = 36.dp
private const val START = 0
private const val END = 1
