package app.gameport.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.steam.SignInLog
import app.gameport.core.sync.SignInReport
import app.gameport.core.sync.SignInReportResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class SignInDetailsViewModel @Inject constructor(private val report: SignInReport) : ViewModel() {
    val failed: StateFlow<Boolean> = SignInLog.failed

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()
    private val _result = MutableStateFlow<SignInReportResult?>(null)
    val result: StateFlow<SignInReportResult?> = _result.asStateFlow()

    init {
        viewModelScope.launch { SignInLog.tries.collect { _result.value = null } }
    }

    fun onSendClicked() {
        if (!_sending.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            _result.value = report.send()
            _sending.value = false
        }
    }
}

/** After a sign-in that went wrong: a button that sends its details, or saves them when they cannot be sent. No account is needed for it. */
@Composable
internal fun SignInDetails(viewModel: SignInDetailsViewModel = hiltViewModel()) {
    // The time spent away from GamePort, with the phone in hand, is part of the story.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { SignInLog.note("GamePort is no longer on the screen") }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { SignInLog.note("GamePort is on the screen") }
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    if (!failed) return
    val sending by viewModel.sending.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        GlassButton(onClick = viewModel::onSendClicked, enabled = !sending) { ButtonLabel(Icons.Filled.BugReport, R.string.auth_details_send) }
        Text(
            text = when (val done = result) {
                null -> stringResource(R.string.auth_details_hint)
                SignInReportResult.Sent -> stringResource(R.string.auth_details_sent)
                is SignInReportResult.Saved -> stringResource(R.string.auth_details_saved, done.fileName)
                SignInReportResult.Failed -> stringResource(R.string.auth_details_failed)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
