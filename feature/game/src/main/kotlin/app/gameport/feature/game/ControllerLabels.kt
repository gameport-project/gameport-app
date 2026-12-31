package app.gameport.feature.game

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.model.ControlRef
import app.gameport.core.model.ControllerPreset
import app.gameport.core.model.Hand

@Composable
internal fun presetName(preset: ControllerPreset): String = stringResource(
    when (preset) {
        ControllerPreset.FACE_BUTTONS -> R.string.controllers_preset_faces
        ControllerPreset.DPAD_VERTICAL -> R.string.controllers_preset_dpad_vertical
        ControllerPreset.DPAD_HORIZONTAL -> R.string.controllers_preset_dpad_horizontal
    },
)

@Composable
internal fun presetHint(preset: ControllerPreset): String = stringResource(
    when (preset) {
        ControllerPreset.FACE_BUTTONS -> R.string.controllers_preset_faces_hint
        ControllerPreset.DPAD_VERTICAL -> R.string.controllers_preset_dpad_vertical_hint
        ControllerPreset.DPAD_HORIZONTAL -> R.string.controllers_preset_dpad_horizontal_hint
    },
)

@Composable
internal fun controlLabel(group: String): String = when (group) {
    "trigger" -> stringResource(R.string.control_trigger)
    "squeeze" -> stringResource(R.string.control_squeeze)
    "thumbstick" -> stringResource(R.string.control_thumbstick)
    "menu" -> stringResource(R.string.control_menu)
    "view" -> stringResource(R.string.control_view)
    "bumper", "shoulder" -> stringResource(R.string.control_bumper)
    "thumbrest" -> stringResource(R.string.control_thumbrest)
    "system" -> stringResource(R.string.control_system)
    "dpad_up" -> stringResource(R.string.control_dpad_up)
    "dpad_down" -> stringResource(R.string.control_dpad_down)
    "dpad_left" -> stringResource(R.string.control_dpad_left)
    "dpad_right" -> stringResource(R.string.control_dpad_right)
    "a", "b", "x", "y" -> stringResource(R.string.control_button, group.uppercase())
    else -> group.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
internal fun targetLabel(target: ControlRef): String =
    stringResource(R.string.controllers_target, stringResource(if (target.hand == Hand.LEFT) R.string.controllers_left_short else R.string.controllers_right_short), controlLabel(target.group))

/** The words for each table of the game that can be put forward, and what it means at the next start. */
internal fun tableName(choice: app.gameport.core.model.PresentedControllers): Int = when (choice) {
    app.gameport.core.model.PresentedControllers.AUTO -> R.string.controllers_preset_auto
    app.gameport.core.model.PresentedControllers.FRAME -> R.string.controllers_kind_frame
    app.gameport.core.model.PresentedControllers.TOUCH -> R.string.controllers_kind_touch
}

internal fun tableHint(choice: app.gameport.core.model.PresentedControllers): Int = when (choice) {
    app.gameport.core.model.PresentedControllers.AUTO -> R.string.controllers_table_auto_hint
    app.gameport.core.model.PresentedControllers.FRAME -> R.string.controllers_table_frame_hint
    app.gameport.core.model.PresentedControllers.TOUCH -> R.string.controllers_table_touch_hint
}

internal val ORDER = listOf("thumbstick", "trigger", "squeeze", "bumper", "shoulder", "a", "b", "x", "y", "menu", "view", "dpad_up", "dpad_down", "dpad_left", "dpad_right")
