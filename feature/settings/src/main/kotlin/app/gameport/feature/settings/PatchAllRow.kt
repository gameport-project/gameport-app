package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.outlined.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gameport.core.designsystem.component.AdaptiveSettingRow
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.Shapes
import app.gameport.core.model.PatchAllInfo

/** The games patched by an older GamePort, and the button that patches them all again. */
@Composable
internal fun PatchAllRow(info: PatchAllInfo, onPatchAll: () -> Unit) {
    val progress = info.progress
    AdaptiveSettingRow(
        stringResource(R.string.settings_patch_all),
        text = when {
            info.running && progress != null -> stringResource(R.string.settings_patch_all_running, (progress.done + 1).coerceAtMost(progress.total), progress.total)
            info.behind == 0 -> stringResource(R.string.settings_patch_all_none)
            else -> stringResource(R.string.settings_patch_all_description, info.behind)
        },
        icon = Icons.Outlined.Build,
    ) {
        PillButton(
            stringResource(if (info.running) R.string.settings_patch_all_show else R.string.settings_patch_all_button), Icons.Filled.Build,
            onPatchAll, Modifier, enabled = info.behind > 0 || info.running,
        )
    }
}
