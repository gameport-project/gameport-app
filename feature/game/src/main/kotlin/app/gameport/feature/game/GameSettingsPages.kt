package app.gameport.feature.game

import app.gameport.core.designsystem.component.GlassTextField
import androidx.compose.material.icons.filled.Add
import app.gameport.core.designsystem.layout.dialogMaxHeight
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.component.WindowDialog
import app.gameport.core.designsystem.component.WindowButtonHeight
import app.gameport.core.designsystem.component.GlassSlider
import app.gameport.core.designsystem.component.ChoiceChips
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.NoteLine
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.SettingCard
import app.gameport.core.designsystem.component.SwitchRow
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.model.GameSettings
import app.gameport.core.model.LaunchOption
import app.gameport.core.model.LaunchOptions
import app.gameport.core.model.PlayerDefaults

/** The parts of a game's settings page, in the order they are listed, each under its own label. */
internal enum class GameSection(val title: Int) {
    COMFORT(R.string.game_settings_comfort),
    START(R.string.game_settings_section_start),
    CHANNELS(R.string.game_settings_channels),
    EXTRA(R.string.extra_title),
    PATCH(R.string.game_settings_patch),
    DEVICE(R.string.game_settings_section_device),
}

/** The label above a group of cards. */
@Composable
internal fun SectionLabel(section: GameSection) {
    Text(
        stringResource(section.title),
        Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A card with one button beside its words, under them where the card is narrow. */
@Composable
private fun ActionCard(title: String, text: String?, icon: ImageVector, control: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit = {}) {
    SettingCard(title, text = text, icon = icon, controlWidth = ACTION_WIDTH, control = control, content = content)
}

private val ACTION_WIDTH = 260.dp

@Composable
internal fun GraphicsCacheSettings(requested: Boolean, onClear: () -> Unit) {
    ActionCard(
        stringResource(R.string.game_settings_graphics_cache),
        stringResource(R.string.gameperf_cache),
        Icons.Filled.CleaningServices,
        control = { PillButton(stringResource(R.string.gameperf_cache_action), Icons.Filled.Delete, onClear, enabled = !requested, height = WindowButtonHeight) },
    ) {
        if (requested) NoteLine(stringResource(R.string.gameperf_cache_requested), Icons.Filled.CheckCircle, CompatOrange)
    }
}

/** What state the patch is in, and the buttons that redo it or take it away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatchSettings(busy: Boolean, removed: Boolean, outdated: Boolean, onRepatch: () -> Unit, onRemove: () -> Unit) {
    val state = when {
        busy -> R.string.game_settings_patch_running
        removed -> R.string.game_settings_patch_removed
        outdated -> R.string.game_settings_patch_outdated
        else -> R.string.game_settings_patch_current
    }
    val current = !busy && !removed && !outdated
    SettingCard(
        stringResource(state),
        text = stringResource(R.string.game_settings_patch_description),
        icon = if (current) Icons.Filled.Check else Icons.Filled.Info,
        control = if (current) ({ Text(stringResource(R.string.game_settings_patch_up_to_date), color = OkGreen, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)) }) else null,
    )
    SettingCard(
        stringResource(R.string.game_settings_patch),
        icon = Icons.Filled.Build,
        controlWidth = 420.dp,
        control = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    stringResource(if (removed) R.string.game_settings_apply_patch else R.string.game_settings_repatch),
                    Icons.Filled.Build,
                    onRepatch,
                    kind = if (outdated || removed) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                    enabled = !busy,
                    height = WindowButtonHeight,
                )
                if (!removed) PillButton(stringResource(R.string.game_settings_remove_patch), Icons.Filled.Close, onRemove, kind = ButtonKind.DESTRUCTIVE, enabled = !busy, height = WindowButtonHeight)
            }
        },
    )
}

@Composable
internal fun PermissionSettings(intent: () -> Intent?) {
    val context = LocalContext.current
    ActionCard(
        stringResource(R.string.game_settings_permissions),
        stringResource(R.string.game_settings_permissions_description),
        Icons.Filled.Lock,
        control = { PillButton(stringResource(R.string.game_settings_permissions_open), Icons.Filled.Lock, { intent()?.let { runCatching { context.startActivity(it) } } }, height = WindowButtonHeight) },
    )
}

@Composable
internal fun UninstallSettings(onUninstall: () -> Unit) {
    ActionCard(
        stringResource(R.string.game_settings_uninstall),
        stringResource(R.string.game_settings_uninstall_description),
        Icons.Filled.Delete,
        control = { PillButton(stringResource(R.string.game_settings_uninstall), Icons.Filled.Delete, onUninstall, kind = ButtonKind.DESTRUCTIVE, height = WindowButtonHeight) },
    )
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
        controlWidth = 300.dp,
        control = {
            Row(Modifier.width(300.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassSlider(
                    value = height,
                    onValueChange = onHeight,
                    modifier = Modifier.weight(1f),
                    range = PlayerDefaults.HEIGHT_RANGE_CM,
                    enabled = settings.seated,
                )
                Text("$height cm", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            }
        },
    ) {
        Text(stringResource(R.string.game_settings_height_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!settings.followsDefaults) {
        ActionCard(
            stringResource(R.string.game_settings_use_global_title),
            "${defaults.heightCm} cm",
            Icons.Filled.Refresh,
            control = { PillButton(stringResource(R.string.game_settings_use_it), Icons.Filled.Refresh, onUseGlobal, height = WindowButtonHeight) },
        )
    }
}

/** The arguments the game can be started with, chosen in a window. What is picked at first is what GamePort's list gives ([listed]), else what Steam marks for VR. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LaunchArgumentsSection(options: List<LaunchOption>, listed: Boolean, picked: Set<String>?, effective: Set<String>, onPicked: (Set<String>?) -> Unit) {
    val source = when {
        picked != null -> R.string.game_settings_launch_own
        listed -> R.string.game_settings_launch_listed
        else -> R.string.game_settings_launch_suggested
    }
    val count = if (effective.isEmpty()) stringResource(R.string.game_settings_launch_nothing) else stringResource(R.string.game_settings_launch_picked, effective.size)
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingCard(
        stringResource(R.string.game_settings_launch),
        text = "${stringResource(source)} · $count",
        icon = Icons.Filled.Terminal,
        controlWidth = 440.dp,
        control = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(R.string.game_settings_launch_choose), Icons.Filled.Terminal, { choosing = true }, height = WindowButtonHeight)
                if (picked != null) {
                    PillButton(stringResource(if (listed) R.string.game_settings_launch_reset_listed else R.string.game_settings_launch_reset), Icons.Filled.Refresh, { onPicked(null) }, height = WindowButtonHeight)
                }
            }
        },
    )
    if (choosing) LaunchArgumentsDialog(options, effective, onPicked) { choosing = false }
}

/** Each argument picked or not, with what Steam says of it. Several can be picked: the window stays until it is closed. */
@Composable
internal fun LaunchArgumentsDialog(options: List<LaunchOption>, effective: Set<String>, onPicked: (Set<String>?) -> Unit, onDone: () -> Unit) {
    WindowDialog(
        onDismissRequest = onDone,
        icon = Icons.Filled.Terminal,
        title = stringResource(R.string.game_settings_launch_choose),
        text = stringResource(R.string.game_settings_launch_description),
        maxHeight = dialogMaxHeight(),
        buttons = listOf({ PillButton(stringResource(R.string.game_settings_done), Icons.Filled.Check, onDone, it, kind = ButtonKind.PRIMARY, height = WindowButtonHeight) }),
    ) {
        if (options.isNotEmpty()) {
            ChoiceChips(
                options,
                selected = { it.arguments in effective },
                label = { it.arguments },
                onClick = { onPicked(LaunchOptions.toggled(effective, it.arguments)) },
                caption = stringResource(R.string.game_settings_launch_arguments),
            )
        }
        var typed by rememberSaveable { mutableStateOf("") }
        val added = LaunchOptions.added(effective, typed)
        GlassTextField(
            value = typed,
            onValueChange = { typed = it },
            label = stringResource(R.string.game_settings_launch_manual),
            why = stringResource(R.string.game_settings_launch_manual_why),
        )
        if (added == null && typed.isNotBlank()) {
            Text(stringResource(R.string.game_settings_launch_refused), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        PillButton(
            stringResource(R.string.game_settings_launch_add),
            Icons.Filled.Add,
            {
                added?.let {
                    onPicked(it)
                    typed = ""
                }
            },
            enabled = added != null,
            height = WindowButtonHeight,
        )
        options.forEach { option ->
            option.description?.takeIf { it.isNotBlank() }?.let {
                Text("${option.arguments} · $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
