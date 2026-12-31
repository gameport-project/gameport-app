package app.gameport.feature.game

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.AccentSlider
import app.gameport.core.designsystem.component.BackdropMenuItem
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.MenuButton
import app.gameport.core.designsystem.component.NoteLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.model.GameSettings
import app.gameport.core.model.LaunchOption
import app.gameport.core.model.LaunchOptions
import app.gameport.core.model.PlayerDefaults

/** The categories of a game's settings, listed on the left as the application's own are. */
internal enum class GameCategory(val title: Int, val icon: ImageVector) {
    PATCH(R.string.game_settings_patch, Icons.Filled.Build),
    PERMISSIONS(R.string.game_settings_permissions, Icons.Filled.Lock),
    EXTRA(R.string.extra_title, Icons.Filled.Extension),
    CHANNELS(R.string.game_settings_channels, Icons.AutoMirrored.Filled.CallSplit),
    LAUNCH(R.string.game_settings_launch, Icons.Filled.Terminal),
    LIBRARIES(R.string.game_settings_libraries, Icons.Filled.FolderZip),
    GRAPHICS_CACHE(R.string.game_settings_graphics_cache, Icons.Filled.CleaningServices),
    COMFORT(R.string.game_settings_comfort, Icons.Filled.Chair),
    UNINSTALL(R.string.game_settings_uninstall, Icons.Filled.Delete),
}

@Composable
internal fun GameCategoryItem(entry: GameCategory, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    PillButton(stringResource(entry.title), entry.icon, onClick, modifier, kind = if (selected) ButtonKind.PRIMARY else ButtonKind.SECONDARY, height = 48.dp)
}

@Composable
internal fun GraphicsCacheSettings(requested: Boolean, onClear: () -> Unit) {
    SettingCard(stringResource(R.string.game_settings_graphics_cache), text = stringResource(R.string.gameperf_cache), icon = Icons.Filled.CleaningServices) {
        PillButton(stringResource(R.string.gameperf_cache_action), Icons.Filled.Delete, onClear, enabled = !requested)
        if (requested) NoteLine(stringResource(R.string.gameperf_cache_requested), Icons.Filled.CheckCircle, CompatOrange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatchSettings(busy: Boolean, removed: Boolean, outdated: Boolean, onRepatch: () -> Unit, onRemove: () -> Unit) {
    val state = when {
        busy -> R.string.game_settings_patch_running
        removed -> R.string.game_settings_patch_removed
        outdated -> R.string.game_settings_patch_outdated
        else -> R.string.game_settings_patch_current
    }
    SettingCard(stringResource(state), text = stringResource(R.string.game_settings_patch_description), icon = Icons.Filled.Build) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                stringResource(if (removed) R.string.game_settings_apply_patch else R.string.game_settings_repatch),
                Icons.Filled.Build,
                onRepatch,
                kind = if (outdated || removed) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                enabled = !busy,
            )
            if (!removed) PillButton(stringResource(R.string.game_settings_remove_patch), Icons.Filled.Close, onRemove, kind = ButtonKind.DESTRUCTIVE, enabled = !busy)
        }
    }
}

@Composable
internal fun PermissionSettings(intent: () -> Intent?) {
    val context = LocalContext.current
    SettingCard(stringResource(R.string.game_settings_permissions), text = stringResource(R.string.game_settings_permissions_description), icon = Icons.Filled.Lock) {
        PillButton(stringResource(R.string.game_settings_permissions_open), Icons.Filled.Lock, { intent()?.let { runCatching { context.startActivity(it) } } })
    }
}

@Composable
internal fun UninstallSettings(onUninstall: () -> Unit) {
    SettingCard(stringResource(R.string.game_settings_uninstall), text = stringResource(R.string.game_settings_uninstall_description), icon = Icons.Filled.Delete) {
        PillButton(stringResource(R.string.game_settings_uninstall), Icons.Filled.Delete, onUninstall, kind = ButtonKind.DESTRUCTIVE)
    }
}

@Composable
internal fun ComfortSettings(settings: GameSettings, defaults: PlayerDefaults, onSeated: (Boolean) -> Unit, onHeight: (Int) -> Unit, onUseGlobal: () -> Unit) {
    SwitchRow(
        stringResource(R.string.game_settings_seated),
        checked = settings.seated,
        onCheckedChange = onSeated,
        text = stringResource(R.string.game_settings_seated_description),
        icon = Icons.Filled.Chair,
    )
    val height = settings.effectiveHeightCm(defaults)
    SettingCard(
        stringResource(R.string.game_settings_height, height),
        text = stringResource(if (settings.followsDefaults) R.string.game_settings_height_global else R.string.game_settings_height_own),
        icon = Icons.Filled.Height,
    ) {
        AccentSlider(
            value = height.toFloat(),
            onValueChange = { onHeight(it.toInt()) },
            valueRange = PlayerDefaults.HEIGHT_RANGE_CM.first.toFloat()..PlayerDefaults.HEIGHT_RANGE_CM.last.toFloat(),
            color = MaterialTheme.colorScheme.primary,
            enabled = settings.seated,
        )
        if (!settings.followsDefaults) PillButton(stringResource(R.string.game_settings_use_global, defaults.heightCm), Icons.Filled.Refresh, onUseGlobal)
        Text(stringResource(R.string.game_settings_height_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The arguments the game can be started with, each one picked or not. What is picked at first is what GamePort's list gives ([listed]), else what Steam marks for VR. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LaunchArgumentsSection(options: List<LaunchOption>, listed: Boolean, picked: Set<String>?, effective: Set<String>, onPicked: (Set<String>?) -> Unit) {
    val source = when {
        picked != null -> R.string.game_settings_launch_own
        listed -> R.string.game_settings_launch_listed
        else -> R.string.game_settings_launch_suggested
    }
    SettingCard(stringResource(R.string.game_settings_launch), text = stringResource(R.string.game_settings_launch_description), icon = Icons.Filled.Terminal) {
        Text(stringResource(source), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuButton(
                if (effective.isEmpty()) stringResource(R.string.game_settings_launch_nothing) else stringResource(R.string.game_settings_launch_picked, effective.size),
                Icons.Filled.Tune,
            ) {
                options.forEach { option ->
                    // Several can be picked: the list stays open.
                    BackdropMenuItem(option.arguments, { onPicked(LaunchOptions.toggled(effective, option.arguments)) }, selected = option.arguments in effective, text = option.description)
                }
            }
            if (picked != null) {
                PillButton(stringResource(if (listed) R.string.game_settings_launch_reset_listed else R.string.game_settings_launch_reset), Icons.Filled.Refresh, { onPicked(null) })
            }
        }
    }
}
