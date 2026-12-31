package app.gameport.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WindowHeader
import app.gameport.core.designsystem.shell.ShellWindow
import app.gameport.core.model.DisplaySettings
import app.gameport.core.settings.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class LookViewModel @Inject constructor(private val settings: UserSettings) : ViewModel() {
    val display = settings.display
    fun change(change: (DisplaySettings) -> DisplaySettings) = settings.updateDisplay(change)
}

/** The quick personalisation, opened by the palette of the header: the same block as at the top of Settings > Appearance, and the way there. */
@Composable
fun LookWindow(open: Boolean, onClose: () -> Unit, onAllSettings: () -> Unit) {
    if (!open) return
    // Taken here: the window itself is composed in the shell.
    val viewModel: LookViewModel = hiltViewModel()
    ShellWindow(open = true, onDismiss = onClose) {
        val display by viewModel.display.collectAsStateWithLifecycle()
        WindowHeader(stringResource(R.string.look_title), stringResource(R.string.look_close), onClose)
        LookControls(display, viewModel::change)
        PillButton(stringResource(R.string.look_all), null, onAllSettings, Modifier.fillMaxWidth(), trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight)
    }
}
