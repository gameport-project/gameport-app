package app.gameport.feature.settings

import app.gameport.core.designsystem.component.TiledDialogTitle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.AgePolicy
import app.gameport.core.settings.AgeStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class AgeViewModel @Inject constructor(private val store: AgeStore) : ViewModel() {
    val said: StateFlow<Boolean?> = store.said
    val canSeeAdult: StateFlow<Boolean> = store.canSeeAdult

    fun onAnswer(adult: Boolean) = store.answer(adult)
}

/** Asks once whether the player is an adult, as long as the question was not answered. The settings page has the switch to change the answer. */
@Composable
fun AgeAsk(viewModel: AgeViewModel = hiltViewModel()) {
    val said by viewModel.said.collectAsStateWithLifecycle()
    if (said != null) return
    BackdropDialog(
        // The question is answered, not closed.
        onDismissRequest = {},
        title = { TiledDialogTitle(Icons.Filled.Person, stringResource(R.string.age_title)) },
        text = { Text(stringResource(R.string.age_text, AgePolicy.ADULT_AGE)) },
        confirmButton = { PillButton(stringResource(R.string.age_yes, AgePolicy.ADULT_AGE), Icons.Filled.Check, { viewModel.onAnswer(true) }, Modifier, ButtonKind.PRIMARY) },
        dismissButton = { PillButton(stringResource(R.string.age_no), Icons.Filled.Close, { viewModel.onAnswer(false) }, Modifier) },
    )
}
