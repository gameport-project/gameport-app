package app.gameport.feature.game

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.filled.Check
import app.gameport.core.designsystem.layout.dialogMaxHeight
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WindowDialog
import app.gameport.core.designsystem.component.ChoiceChips
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import app.gameport.core.designsystem.component.WindowButtonHeight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.BackdropMenuItem
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.MenuButton
import app.gameport.core.model.ControllerMapping
import app.gameport.core.model.ControllerPreset
import app.gameport.core.model.SavedControllerProfile

/** Ready-made mappings for the cases that come back from game to game: one touch instead of adding and removing links by hand. */
@Composable
internal fun PresetMenu(mapping: ControllerMapping, onAutomaticChosen: () -> Unit, onPreset: (ControllerPreset) -> Unit) {
    // The automatic mapping is in effect while nothing is customised, even when it happens to match a preset: the choice shows "Automatic", not that preset.
    val onAutomatic = !mapping.enabled || mapping.overrides.isEmpty()
    // "Automatic" says which of the presets its mapping is, when it is one: the player sees what is chosen for them.
    val autoPreset = remember(mapping.detected, mapping.listedMapping) { ControllerPreset.matching(mapping.copy(enabled = false, overrides = emptyMap()).allocation()) }
    val autoLabel = autoPreset?.let { stringResource(R.string.controllers_preset_auto_named, presetName(it)) } ?: stringResource(R.string.controllers_preset_auto)
    // The chosen preset is stored, not guessed: any hand-made retouch clears it, so a touched-up mapping shows "Custom".
    val currentPreset = if (onAutomatic) null else mapping.chosenPreset
    // Only the presets that change something for this game are offered: one that touches controls the game does not use would do nothing.
    val offered = remember(mapping.detected) { ControllerPreset.entries.filter { it.changesFor(mapping.detected).isNotEmpty() } }
    val shown = when {
        onAutomatic -> autoLabel
        currentPreset != null -> presetName(currentPreset)
        else -> stringResource(R.string.controllers_preset_custom)
    }
    var choosing by rememberSaveable { mutableStateOf(false) }
    PillButton(stringResource(R.string.controllers_preset_label, shown), Icons.Filled.Tune, { choosing = true }, height = WindowButtonHeight)
    if (!choosing) return
    // Automatic first, then what changes something here, then "Custom", which only says that the links were retouched by hand.
    val choices: List<PresetEntry> = buildList {
        add(PresetEntry(autoLabel, stringResource(R.string.controllers_preset_auto_hint), onAutomatic) { if (mapping.enabled) onAutomaticChosen() })
        offered.forEach { preset -> add(PresetEntry(presetName(preset), presetHint(preset), currentPreset == preset) { onPreset(preset) }) }
        if (!onAutomatic && currentPreset == null) add(PresetEntry(stringResource(R.string.controllers_preset_custom), null, true) {})
    }
    WindowDialog(
        onDismissRequest = { choosing = false },
        icon = Icons.Filled.Tune,
        title = stringResource(R.string.controllers_preset_title),
        text = stringResource(R.string.controllers_preset_text),
        maxHeight = dialogMaxHeight(),
        buttons = listOf({ PillButton(stringResource(R.string.game_settings_done), Icons.Filled.Check, { choosing = false }, it, kind = ButtonKind.PRIMARY, height = WindowButtonHeight) }),
    ) {
        // The preset replaces the links of its family and freezes the rest; the choice is remembered. One step, so one undo takes it back.
        ChoiceChips(choices, selected = { it.selected }, label = { it.name }, onClick = { if (!it.selected) it.choose() }, caption = stringResource(R.string.controllers_preset_title))
        choices.firstOrNull { it.selected }?.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** One preset as the window offers it. */
private class PresetEntry(val name: String, val hint: String?, val selected: Boolean, val choose: () -> Unit)

/** The mappings the player kept for this game: one touch to come back to one after trying another, and a mapping made by hand is no longer lost. */
@Composable
internal fun ProfilesMenu(mapping: ControllerMapping, profiles: List<SavedControllerProfile>, onSaveAsked: () -> Unit, onApply: (SavedControllerProfile) -> Unit, onDelete: (String) -> Unit) {
    val onAutomatic = !mapping.enabled || mapping.overrides.isEmpty()
    // Only a customised mapping is kept: the automatic one is always one touch away.
    val canSave = !onAutomatic
    MenuButton(stringResource(R.string.controllers_profiles_button, profiles.size), Icons.Filled.BookmarkBorder, height = WindowButtonHeight) { close ->
        BackdropMenuItem(
            stringResource(R.string.controllers_profiles_save),
            { close(); onSaveAsked() },
            selected = false,
            text = if (canSave) null else stringResource(R.string.controllers_profiles_need_custom),
            icon = Icons.Filled.Save,
            enabled = canSave,
        )
        if (profiles.isEmpty()) BackdropMenuItem(stringResource(R.string.controllers_profiles_empty), {}, selected = false, enabled = false)
        profiles.forEach { profile ->
            // The profile the game has now carries a check: same links, same preset.
            BackdropMenuItem(profile.name, { close(); onApply(profile) }, selected = !onAutomatic && profile.overrides == mapping.overrides) {
                CircleButton(Icons.Filled.Delete, stringResource(R.string.controllers_profiles_delete, profile.name), { onDelete(profile.name) })
            }
        }
    }
}

/**
 * Which table of the game is read, as a drop-down: its button says the one in use and each entry says in small letters what it means. For "Automatic", the controllers and the profile the
 * game was read through at its last start, once known.
 */
@Composable
internal fun TableChoice(
    offered: List<app.gameport.core.model.PresentedControllers>,
    selected: app.gameport.core.model.PresentedControllers,
    used: ControllerChoiceState.UsedTable?,
    completedByFrame: Boolean,
    withPlugin: Boolean,
    onChoose: (app.gameport.core.model.PresentedControllers) -> Unit,
) {
    // The table the game is read through, and, when GamePort added to it controls that only the Steam Frame's table of the game has (the d-pad, X and Y of the right hand), that it did.
    val autoName = used?.let {
        stringResource(if (completedByFrame) R.string.controllers_auto_detail_completed else if (withPlugin) R.string.controllers_auto_detail_plugin else R.string.controllers_auto_detail, stringResource(kindName(it.kind)))
    } ?: stringResource(R.string.controllers_preset_auto)
    val shown = if (selected == app.gameport.core.model.PresentedControllers.AUTO) autoName else stringResource(tableName(selected))
    MenuButton(stringResource(R.string.controllers_table_label, shown), Icons.Filled.SportsEsports, height = WindowButtonHeight) { close ->
        offered.forEach { choice ->
            BackdropMenuItem(stringResource(tableName(choice)), { close(); onChoose(choice) }, selected = choice == selected, text = stringResource(tableHint(choice)))
        }
    }
}
