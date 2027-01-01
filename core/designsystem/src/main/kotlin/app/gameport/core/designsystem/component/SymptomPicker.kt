package app.gameport.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.R
import app.gameport.core.model.Symptom

/** The words of a symptom, the way the player reads them in a report. */
@Composable
fun symptomLabel(symptom: Symptom): String = stringResource(
    when (symptom) {
        Symptom.NO_IMAGE -> R.string.symptom_no_image
        Symptom.FLAT_WINDOW -> R.string.symptom_flat_window
        Symptom.CLOSES -> R.string.symptom_closes
        Symptom.STUCK_LOADING -> R.string.symptom_stuck_loading
        Symptom.NO_CONTROLS -> R.string.symptom_no_controls
        Symptom.CONTROLS_NOTHING -> R.string.symptom_controls_nothing
        Symptom.CONTROLS_BUTTON -> R.string.symptom_controls_button
        Symptom.CONTROLS_HANDS -> R.string.symptom_controls_hands
        Symptom.NO_SOUND -> R.string.symptom_no_sound
        Symptom.NO_ONLINE -> R.string.symptom_no_online
        Symptom.SLOW -> R.string.symptom_slow
        Symptom.NO_PASSTHROUGH -> R.string.symptom_no_passthrough
        Symptom.VISUAL -> R.string.symptom_visual
        Symptom.OTHER -> R.string.symptom_other
    },
)

/** What went wrong as pills to tick, all in view. What says more about a symptom shows once that one is ticked. */
@Composable
fun SymptomChips(selected: Set<Symptom>, onToggle: (Symptom) -> Unit) {
    ChoiceChips(
        Symptom.entries.filter { symptom -> symptom.parent?.let { it in selected } != false },
        selected = { it in selected },
        label = { symptomLabel(it) },
        onClick = onToggle,
        caption = stringResource(R.string.symptom_picker_label),
    )
}
