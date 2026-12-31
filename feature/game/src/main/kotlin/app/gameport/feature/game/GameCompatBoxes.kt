package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AccentSlider
import app.gameport.core.designsystem.component.BackdropMenuItem
import app.gameport.core.designsystem.component.ChoiceCard
import app.gameport.core.designsystem.component.MenuButton
import app.gameport.core.designsystem.component.NoteLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.KindBlue
import app.gameport.core.model.SteamLanguage
import kotlin.math.roundToInt

/** The language the game is told: the device's own (automatic) or one of Steam's, from a list. */
@Composable
internal fun LanguageBox(chosen: String, onChosen: (String) -> Unit) {
    val automatic = stringResource(R.string.gamecompat_mode_auto)
    SettingCard(stringResource(R.string.gamecompat_language), text = stringResource(R.string.gamecompat_language_legend), icon = Icons.Filled.Language, tint = KindBlue) {
        MenuButton(SteamLanguage.choices.firstOrNull { it.first == chosen }?.second ?: automatic, null) { close ->
            (listOf("" to automatic) + SteamLanguage.choices).forEach { (key, label) ->
                BackdropMenuItem(label, { close(); onChosen(key) }, selected = key == chosen)
            }
        }
    }
}

/**
 * Valve's own Steam client next to GamePort's stand-in, for the lobbies and the network of one game: on unless turned off here, and the card says that the game is given the session of the
 * Steam account. [fits] is false for a game whose patch is older than the option: it is then told that the option waits for the next patch.
 */
@Composable
internal fun OfficialClientBox(on: Boolean, state: app.gameport.core.install.OfficialClientFiles.State, paused: Boolean, fits: Boolean, otherAccount: Boolean, setAside: Boolean, onChosen: (Boolean) -> Unit) {
    val words = app.gameport.core.model.OfficialSteamClient.TEXT
    val french = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "fr"
    ChoiceCard(
        title = words.name(french),
        icon = Icons.Filled.Cloud,
        text = words.text(french) + if (fits) " " + stringResource(R.string.gamecompat_official_client_next_start) else "",
        labels = listOf(R.string.gamecompat_mode_off, R.string.gamecompat_mode_on).map { stringResource(it) },
        selected = if (on) 1 else 0,
        onSelect = { if ((it == 1) != on) onChosen(it == 1) },
        note = stringResource(R.string.gamecompat_official_client_downloading).takeIf { on && !paused && state == app.gameport.core.install.OfficialClientFiles.State.DOWNLOADING },
        warning = when {
            !on -> null
            paused -> stringResource(R.string.gamecompat_official_client_paused)
            !fits -> stringResource(R.string.gamecompat_official_client_needs_patch)
            otherAccount -> stringResource(R.string.gamecompat_official_client_other_account)
            setAside -> stringResource(R.string.gamecompat_official_client_set_aside)
            state == app.gameport.core.install.OfficialClientFiles.State.FAILED -> stringResource(R.string.gamecompat_official_client_failed)
            else -> null
        },
    )
}

/**
 * The tilt of the hands of a game that follows the palm: three sliders, in degrees, and a button that takes it back to none. Offered only for a game the layer saw bind a palm pose,
 * and none by default. A slider is committed when released (a drag does not write the settings at each step); a running game takes the change within a second.
 */
@Composable
internal fun HandTiltBox(tilt: app.gameport.core.model.HandTilt, onChosen: (app.gameport.core.model.HandTilt) -> Unit) {
    SettingCard(stringResource(R.string.gamecompat_hand_tilt), text = stringResource(R.string.gamecompat_hand_tilt_legend), icon = Icons.Filled.PanTool, tint = KindBlue) {
        TiltRow(stringResource(R.string.gamecompat_hand_tilt_pitch), tilt.pitch) { onChosen(tilt.copy(pitch = it)) }
        TiltRow(stringResource(R.string.gamecompat_hand_tilt_yaw), tilt.yaw) { onChosen(tilt.copy(yaw = it)) }
        TiltRow(stringResource(R.string.gamecompat_hand_tilt_roll), tilt.roll) { onChosen(tilt.copy(roll = it)) }
        PillButton(stringResource(R.string.gamecompat_hand_tilt_reset), Icons.Filled.Refresh, { onChosen(app.gameport.core.model.HandTilt.NONE) }, enabled = !tilt.isNone)
    }
}

@Composable
private fun TiltRow(label: String, value: Int, onChosen: (Int) -> Unit) {
    var shown by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(min = 72.dp))
        AccentSlider(
            value = shown,
            onValueChange = { shown = it },
            onValueChangeFinished = { onChosen(app.gameport.core.model.HandTilt.clamp(shown.roundToInt())) },
            valueRange = -app.gameport.core.model.HandTilt.LIMIT.toFloat()..app.gameport.core.model.HandTilt.LIMIT.toFloat(),
            modifier = Modifier.weight(1f),
        )
        Text("${shown.roundToInt()}°", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 56.dp))
    }
}

/** The switch that forces the Steam Frame's controls on a game whose tables are not known yet. */
@Composable
internal fun UseFrameCard(checked: Boolean, onChecked: (Boolean) -> Unit, warning: String?, hint: String?) {
    SettingCard(
        stringResource(R.string.controllers_use_frame),
        text = stringResource(R.string.controllers_use_frame_legend),
        icon = Icons.Filled.SportsEsports,
        tint = KindBlue,
        controlWidth = 60.dp,
        control = { Switch(checked = checked, onCheckedChange = onChecked) },
    ) {
        if (hint != null) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        if (warning != null) NoteLine(warning, Icons.Filled.Warning, CompatOrange)
    }
}

internal fun kindName(kind: app.gameport.core.model.ControllerProfile.Kind): Int = when (kind) {
    app.gameport.core.model.ControllerProfile.Kind.FRAME -> R.string.controllers_kind_frame
    app.gameport.core.model.ControllerProfile.Kind.TOUCH -> R.string.controllers_kind_touch
    app.gameport.core.model.ControllerProfile.Kind.PICO -> R.string.controllers_kind_pico
    app.gameport.core.model.ControllerProfile.Kind.INDEX -> R.string.controllers_kind_index
    app.gameport.core.model.ControllerProfile.Kind.VIVE -> R.string.controllers_kind_vive
    app.gameport.core.model.ControllerProfile.Kind.SIMPLE -> R.string.controllers_kind_simple
    app.gameport.core.model.ControllerProfile.Kind.GAZE -> R.string.controllers_kind_gaze
    app.gameport.core.model.ControllerProfile.Kind.OTHER -> R.string.controllers_kind_other
}
