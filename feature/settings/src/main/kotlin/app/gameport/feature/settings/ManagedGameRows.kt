package app.gameport.feature.settings

import androidx.compose.foundation.layout.padding
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.CircleButton
import app.gameport.core.designsystem.component.CoverThumb
import app.gameport.core.designsystem.component.GlassChip
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.WorkCard
import app.gameport.core.designsystem.component.focusRing
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.OkGreen
import app.gameport.core.designsystem.theme.Shapes

/** How full the storage is, as a bar, then what is counted in it and what is not. */
@Composable
internal fun StorageSummary(state: SettingsViewModel.ManageState, size: (Long) -> String) {
    val total = state.total
    val all = total.bytes + state.freeBytes
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(10.dp).clip(Shapes.Pill).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(if (all > 0) (total.bytes.toFloat() / all).coerceIn(0f, 1f) else 0f).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        }
        val summary = pluralStringResource(R.plurals.manage_summary_games, state.games.size, state.games.size, size(total.bytes))
        Quiet(summary + " · " + stringResource(R.string.manage_free, size(state.freeBytes)))
        if (state.unfinished.isNotEmpty()) Quiet(stringResource(R.string.manage_summary_unfinished, size(state.unfinishedBytes)))
        if (total.withUnknownExpansion > 0) Quiet(pluralStringResource(R.plurals.manage_unknown_expansion, total.withUnknownExpansion, total.withUnknownExpansion), CompatOrange)
        Quiet(stringResource(R.string.manage_counted))
    }
}

@Composable
private fun Quiet(text: String, colour: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(text, style = MaterialTheme.typography.bodySmall, color = colour)

/** One installed game: what it takes and when it was played, and the actions on it. A press on its words opens its page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ManagedRow(
    game: SettingsViewModel.ManagedGame,
    checked: Boolean,
    size: (Long) -> String,
    onChecked: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onUpdate: () -> Unit,
    onPatch: () -> Unit,
    onUninstall: () -> Unit,
) {
    val footprint = game.footprint
    WorkCard(
        cover = { CoverThumb(game.art, width = 44.dp) },
        info = {
            Column(Modifier.fillMaxWidth().focusRing(Shapes.Row).clip(Shapes.Row).clickable(onClick = onOpen).padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                GameName(game.name)
                val parts = if (footprint.expansionBytes == null) stringResource(R.string.manage_parts_unknown, size(footprint.appBytes))
                else stringResource(if (footprint.expansionRecorded) R.string.manage_parts_recorded else R.string.manage_parts, size(footprint.appBytes), size(footprint.expansionBytes!!))
                val kept = if (footprint.keptBytes > 0) " · " + stringResource(R.string.manage_kept, size(footprint.keptBytes)) else ""
                Quiet(size(footprint.knownBytes) + " · " + parts + kept)
                Quiet(
                    game.lastPlayedMillis?.let { stringResource(R.string.manage_played, DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()) }
                        ?: stringResource(R.string.manage_never_played),
                )
                if (game.updateAvailable || game.patchBehind) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (game.updateAvailable) GlassChip(stringResource(R.string.manage_update_available), accent = OkGreen, textStyle = MaterialTheme.typography.labelSmall, verticalPadding = 2.dp)
                        if (game.patchBehind) GlassChip(stringResource(R.string.manage_patch_behind), accent = CompatOrange, textStyle = MaterialTheme.typography.labelSmall, verticalPadding = 2.dp)
                    }
                }
            }
        },
        actions = {
            PillButton(stringResource(R.string.manage_select), Icons.Filled.Check, { onChecked(!checked) }, Modifier, if (checked) ButtonKind.PRIMARY else ButtonKind.SECONDARY)
            if (game.updateAvailable) CircleButton(Icons.Filled.Download, stringResource(R.string.manage_update), onUpdate, Modifier)
            if (game.patchBehind) CircleButton(Icons.Filled.Build, stringResource(R.string.manage_patch), onPatch, Modifier)
            CircleButton(Icons.Filled.Delete, stringResource(R.string.manage_uninstall), onUninstall, Modifier, ButtonKind.DESTRUCTIVE)
        },
    )
}
