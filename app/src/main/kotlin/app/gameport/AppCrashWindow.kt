package app.gameport

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.gameport.core.designsystem.component.BackdropDialog
import app.gameport.core.sync.AppCrashLog
import app.gameport.core.sync.ReportStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the window about an unexpected end of GamePort stands. It lives as long as the screen, so a turn of the device does not lose it. */
@HiltViewModel
class AppCrashViewModel @Inject constructor() : ViewModel() {
    var open by mutableStateOf(false)
        private set
    var sending by mutableStateOf(false)
        private set
    var result by mutableStateOf<ReportStatus?>(null)
        private set
    val revision = AppCrashLog.revision

    fun look() {
        if (!open && AppCrashLog.claimWindow()) open = true
    }

    fun send() {
        if (sending) return
        sending = true
        viewModelScope.launch {
            result = withContext(Dispatchers.IO) { AppCrashLog.send() }
            sending = false
        }
    }

    fun close() {
        open = false
        result = null
        AppCrashLog.windowClosed()
    }
}

/** "GamePort closed unexpectedly", once for each crash. */
@Composable
fun AppCrashWindow(viewModel: AppCrashViewModel = hiltViewModel()) {
    val revision by viewModel.revision.collectAsStateWithLifecycle()
    LaunchedEffect(revision) { viewModel.look() }
    if (!viewModel.open) return
    val result = viewModel.result
    BackdropDialog(
        onDismissRequest = viewModel::close,
        title = { Text(stringResource(R.string.crash_title)) },
        text = {
            Text(stringResource(when {
                viewModel.sending -> R.string.crash_sending
                result == null -> R.string.crash_text
                result == ReportStatus.SENT -> R.string.crash_sent
                result == ReportStatus.WAITING -> R.string.crash_waiting
                else -> R.string.crash_failed
            }))
        },
        dismissButton = {
            OutlinedButton(onClick = viewModel::close) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.crash_dismiss))
            }
        },
        confirmButton = if (result != null) null else {
            {
                Button(onClick = viewModel::send, enabled = !viewModel.sending) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.crash_send))
                }
            }
        },
    )
}
