package app.gameport.whatsnew

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.gameport.R
import app.gameport.core.designsystem.BackdropDialog
import app.gameport.core.designsystem.GlassButton
import app.gameport.core.designsystem.dialogMaxHeight
import app.gameport.core.install.OfficialClientFiles
import app.gameport.core.settings.GameSettingsStore
import app.gameport.core.settings.OfficialClientStore
import app.gameport.core.steam.SteamLibraryRepository
import app.gameport.core.sync.OfficialClientRuns
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** A game whose last run could not use Valve's own Steam client. */
data class OfficialClientFailure(val appId: Int, val name: String)

/**
 * Tells the player, once a game has closed, that the official Steam client they turned on for its lobbies was not used (see [app.gameport.core.model.OfficialClientBook]). One game at a time, and
 * once for each until something changes. The option is only turned off by the player.
 */
@HiltViewModel
class OfficialClientNoticeViewModel @Inject constructor(
    library: SteamLibraryRepository,
    private val store: OfficialClientStore,
    private val settings: GameSettingsStore,
    private val files: OfficialClientFiles,
    runs: OfficialClientRuns,
) : ViewModel() {
    val failure: StateFlow<OfficialClientFailure?> = combine(library.observeLibrary(), runs.toTell) { loaded, games ->
        loaded.games.filter { it.appId in games }.minByOrNull { it.name.lowercase() }?.let { OfficialClientFailure(it.appId, it.name) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onKeep(appId: Int) = store.update { it.answered(appId) }

    fun onTurnOff(appId: Int) {
        settings.set(appId, settings.get(appId).copy(officialClientAccount = 0L))
        store.update { it.cleared(appId) }
        files.settle()
    }
}

/**
 * The window that says it, closed by one of its two buttons. With nothing to say, the last window of the chain may ask whether a game worked. A message that comes while that one is open
 * waits until it is closed: a description may be being written there.
 */
@Composable
fun OfficialClientNoticeHost(viewModel: OfficialClientNoticeViewModel = hiltViewModel(), verdict: VerdictAskViewModel = hiltViewModel()) {
    val failure by viewModel.failure.collectAsStateWithLifecycle()
    val question by verdict.question.collectAsStateWithLifecycle()
    val followUp by verdict.followUp.collectAsStateWithLifecycle()
    val stale by verdict.stale.collectAsStateWithLifecycle()
    val asking = question != null || followUp != null || stale != null
    var askedFirst by rememberSaveable { mutableStateOf(false) }
    val told = failure
    if (told == null || (askedFirst && asking)) {
        VerdictAskHost(verdict)
        LaunchedEffect(asking) { askedFirst = asking }
        return
    }
    BackdropDialog(
        onDismissRequest = {},
        maxHeight = dialogMaxHeight(),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(24.dp))
                Text(stringResource(R.string.official_client_title, told.name))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.official_client_body))
                Text(stringResource(R.string.official_client_choice), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(R.string.official_client_turn_off, Icons.Filled.LinkOff) { viewModel.onTurnOff(told.appId) }
                Choice(R.string.official_client_keep, Icons.Filled.Check) { viewModel.onKeep(told.appId) }
            }
        },
    )
}

@Composable
private fun Choice(text: Int, icon: ImageVector, onClick: () -> Unit) {
    GlassButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(text), maxLines = 1)
    }
}
