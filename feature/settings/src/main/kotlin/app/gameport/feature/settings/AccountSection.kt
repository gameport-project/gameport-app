package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.AdaptiveSettingRow
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.ScrollDropdown
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.ReturnMode

@Composable
internal fun AccountSection(
    accountName: String?,
    offline: Boolean,
    onOfflineChanged: (Boolean) -> Unit,
    countPlaytime: Boolean,
    onCountPlaytimeChanged: (Boolean) -> Unit,
    sendAchievements: Boolean,
    onSendAchievementsChanged: (Boolean) -> Unit,
    shareVerdicts: Boolean,
    onShareVerdictsChanged: (Boolean) -> Unit,
    returnMode: ReturnMode,
    onReturnModeChanged: (ReturnMode) -> Unit,
    onRefreshLibrary: () -> Unit,
    onSignOut: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.settings_sign_out_confirm_title),
            text = stringResource(R.string.settings_sign_out_confirm_message),
            confirmLabel = stringResource(R.string.settings_sign_out),
            confirmIcon = Icons.AutoMirrored.Filled.Logout,
            dismissLabel = stringResource(R.string.settings_cancel),
            dismissIcon = Icons.Filled.Close,
            onConfirm = onSignOut,
            onDismiss = { confirming = false },
            danger = true,
        )
    }
    SectionText(stringResource(R.string.settings_account_description))
    accountName?.let { Text(stringResource(R.string.settings_signed_in_as, it), style = MaterialTheme.typography.titleMedium) }
    AgeBlock()
    PlainSwitch(R.string.settings_offline, R.string.settings_offline_description, offline, onOfflineChanged)
    PlainSwitch(R.string.settings_playtime, R.string.settings_playtime_description, countPlaytime, onCountPlaytimeChanged)
    PlainSwitch(R.string.settings_send_achievements, R.string.settings_send_achievements_description, sendAchievements, onSendAchievementsChanged)
    PlainSwitch(R.string.settings_share_verdicts, R.string.settings_share_verdicts_description, shareVerdicts, onShareVerdictsChanged)
    AdaptiveSettingRow(stringResource(R.string.settings_return), text = stringResource(R.string.settings_return_description)) {
        ScrollDropdown(ReturnMode.entries, returnMode, { stringResource(returnModeLabel(it)) }, onReturnModeChanged)
    }
    AlertsSettingRow()
    // Reads the library again in the background: nothing is emptied, the games shown stay while it goes on.
    var refreshAsked by remember { mutableStateOf(false) }
    SettingCard(stringResource(R.string.settings_refresh_library), text = stringResource(R.string.settings_refresh_library_description)) {
        if (refreshAsked) Text(stringResource(R.string.settings_refresh_library_asked), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        PillButton(
            stringResource(R.string.settings_refresh_library_button), Icons.Filled.Refresh,
            { refreshAsked = true; onRefreshLibrary() }, Modifier.focusRing(Shapes.Pill),
        )
    }
    PillButton(stringResource(R.string.settings_sign_out), Icons.AutoMirrored.Filled.Logout, { confirming = true }, Modifier.focusRing(Shapes.Pill), ButtonKind.DESTRUCTIVE)
}

/** Whether adult games are shown: the answer to the question asked once, which can be changed here at any time. */
@Composable
private fun AgeBlock(viewModel: AgeViewModel = hiltViewModel()) {
    val canSee by viewModel.canSeeAdult.collectAsStateWithLifecycle()
    SwitchRow(
        stringResource(R.string.settings_age, app.gameport.core.model.AgePolicy.ADULT_AGE), canSee, viewModel::onAnswer,
        Modifier.focusRing(Shapes.Card), text = stringResource(R.string.settings_age_description),
    )
}

private fun returnModeLabel(mode: ReturnMode): Int = when (mode) {
    ReturnMode.NEVER -> R.string.settings_return_never
    ReturnMode.APP -> R.string.settings_return_app
    ReturnMode.LIBRARY -> R.string.settings_return_library
    ReturnMode.ALL -> R.string.settings_return_all
}
