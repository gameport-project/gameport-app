package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.NoAdultContent
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.component.SwitchRow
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
    isHeadset: Boolean,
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
    SettingCard(
        accountName?.let { stringResource(R.string.settings_signed_in_as, it) } ?: stringResource(R.string.settings_category_account),
        text = stringResource(R.string.settings_account_description), icon = Icons.Outlined.Person, controlWidth = 190.dp,
        control = { PillButton(stringResource(R.string.settings_sign_out), Icons.AutoMirrored.Filled.Logout, { confirming = true }, Modifier, ButtonKind.DESTRUCTIVE) },
    )
    // Reads the library again in the background: nothing is emptied, the games shown stay while it goes on.
    var refreshAsked by remember { mutableStateOf(false) }
    SettingCard(
        stringResource(R.string.settings_refresh_library), text = stringResource(R.string.settings_refresh_library_description), icon = Icons.Outlined.Sync,
        controlWidth = 150.dp,
        control = {
            PillButton(stringResource(R.string.settings_refresh_library_button), Icons.Filled.Refresh, { refreshAsked = true; onRefreshLibrary() }, Modifier)
        },
    ) {
        if (refreshAsked) Text(stringResource(R.string.settings_refresh_library_asked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
    PlainSwitch(R.string.settings_playtime, R.string.settings_playtime_description, countPlaytime, Icons.Outlined.Schedule, onCountPlaytimeChanged)
    PlainSwitch(R.string.settings_send_achievements, R.string.settings_send_achievements_description, sendAchievements, Icons.Outlined.EmojiEvents, onSendAchievementsChanged)
    PlainSwitch(R.string.settings_share_verdicts, R.string.settings_share_verdicts_description, shareVerdicts, Icons.Outlined.ThumbUp, onShareVerdictsChanged)
    PlainSwitch(R.string.settings_offline, R.string.settings_offline_description, offline, Icons.Outlined.WifiOff, onOfflineChanged)
    AgeBlock()
    AlertsSettingRow()
    // A device with VR has this with its other game settings.
    if (!isHeadset) ReturnSetting(returnMode, onReturnModeChanged)
}

/** For which games the app comes back once a game is closed. */
@Composable
internal fun ReturnSetting(mode: ReturnMode, onChange: (ReturnMode) -> Unit) {
    SegmentedSetting(
        R.string.settings_return, Icons.AutoMirrored.Outlined.ArrowBack, ReturnMode.entries.toList(), mode,
        { stringResource(returnModeLabel(it)) }, onChange, text = stringResource(R.string.settings_return_description),
    )
}

/** Whether adult games are shown: the answer to the question asked once, which can be changed here at any time. */
@Composable
private fun AgeBlock(viewModel: AgeViewModel = hiltViewModel()) {
    val canSee by viewModel.canSeeAdult.collectAsStateWithLifecycle()
    SwitchRow(
        stringResource(R.string.settings_age, app.gameport.core.model.AgePolicy.ADULT_AGE), canSee, viewModel::onAnswer,
        Modifier, text = stringResource(R.string.settings_age_description), icon = Icons.Outlined.NoAdultContent,
    )
}

private fun returnModeLabel(mode: ReturnMode): Int = when (mode) {
    ReturnMode.NEVER -> R.string.settings_return_never
    ReturnMode.APP -> R.string.settings_return_app
    ReturnMode.LIBRARY -> R.string.settings_return_library
    ReturnMode.ALL -> R.string.settings_return_all
}
