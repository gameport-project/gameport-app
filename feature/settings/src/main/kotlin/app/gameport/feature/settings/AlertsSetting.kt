package app.gameport.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.AdaptiveSettingRow
import app.gameport.core.designsystem.component.ScrollDropdown
import app.gameport.core.model.AlertDisplay
import app.gameport.core.settings.AndroidAlertStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class AlertsSettingViewModel @Inject constructor(private val store: AndroidAlertStore) : ViewModel() {
    val display: StateFlow<AlertDisplay> = store.display

    fun onDisplay(value: AlertDisplay) {
        store.setDisplay(value)
        // A choice made again brings the card back, folded or not.
        if (value == AlertDisplay.BELL_AND_CARD) store.setFolded(false)
    }
}

private fun label(value: AlertDisplay): Int = when (value) {
    AlertDisplay.BELL -> R.string.settings_alerts_bell
    AlertDisplay.BELL_AND_CARD -> R.string.settings_alerts_bell_card
    AlertDisplay.OFF -> R.string.settings_alerts_off
}

/** How the alerts about games that get an Android version show: the bell alone, the bell and a card on the home, or nothing. */
@Composable
fun AlertsSettingRow(viewModel: AlertsSettingViewModel = hiltViewModel()) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    AdaptiveSettingRow(stringResource(R.string.settings_alerts), text = stringResource(R.string.settings_alerts_description)) {
        ScrollDropdown(AlertDisplay.entries, display, { stringResource(label(it)) }, viewModel::onDisplay)
    }
}
