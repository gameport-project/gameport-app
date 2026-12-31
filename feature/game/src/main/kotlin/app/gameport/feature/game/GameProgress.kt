package app.gameport.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.GlassCard
import app.gameport.core.designsystem.component.InstallRow
import app.gameport.core.designsystem.component.InstallStepper
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.component.Stand
import app.gameport.core.designsystem.component.installStatusText
import app.gameport.core.model.ExtraPlanItem
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.stage

/** How many of the extra content still to come are named in the card; the rest are counted. */
private const val EXTRAS_SHOWN = 2

/** The steps an install goes through, with the current one highlighted, what it is doing, and its progress: the same as on the downloads page, in a card of its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstallCard(state: InstallState, speedUnit: SpeedUnit, extras: List<ExtraPlanItem>, onCancel: (() -> Unit)?, onPause: (() -> Unit)? = null, onReopen: (() -> Unit)? = null) {
    val stage = state.stage ?: return
    // Where each extra content stands: the ones in the game's download are in place when the game is downloaded, the others are fetched one after the other once it is installed.
    val rows = extraStands(extras, stage, (state as? InstallState.ExtraContent)?.index)
    val inPlace = rows.count { it.second == Stand.DONE }
    val pending = rows.filter { it.second != Stand.DONE }
    val shown = pending.take(EXTRAS_SHOWN)
    val gameInPlace = state is InstallState.ExtraContent
    GlassCard(Modifier.fillMaxWidth()) {
        InstallStepper(stage, Modifier.fillMaxWidth())
        // The game, then the extra content: the one being put in place has its bar, the game is greyed once it is in place.
        InstallRow(
            name = stringResource(R.string.install_game),
            stand = if (gameInPlace) Stand.DONE else Stand.ACTIVE,
            progress = (state as? InstallState.Downloading)?.progress ?: (state as? InstallState.Installing)?.takeIf { it.step == InstallStep.COPYING }?.progress,
            status = if (gameInPlace) null else installStatusText(state, speedUnit),
            dimmed = gameInPlace,
        )
        shown.forEach { (item, stand) ->
            InstallRow(
                name = item.name,
                stand = stand,
                progress = if (stand == Stand.ACTIVE) (state as? InstallState.ExtraContent)?.progress else null,
                status = when {
                    stand == Stand.ACTIVE -> "${(((state as? InstallState.ExtraContent)?.progress ?: 0f) * 100).toInt()}%"
                    item.withGame -> stringResource(R.string.install_extra_with_game)
                    else -> null
                },
                dimmed = false,
            )
        }
        val more = pending.size - shown.size
        if (inPlace > 0 || more > 0) {
            Text(
                listOfNotNull(
                    if (inPlace > 0) stringResource(R.string.install_extras_in_place, inPlace) else null,
                    if (more > 0) stringResource(R.string.install_extras_more, more) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The confirmation first, only while Android waits for it; the two others stay for the whole install, greyed when they cannot be used in this step.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state is InstallState.Installing && onReopen != null) {
                PillButton(stringResource(R.string.game_reopen_confirmation), Icons.Filled.OpenInNew, onReopen, kind = ButtonKind.PRIMARY)
            }
            PillButton(stringResource(R.string.game_pause), Icons.Filled.Pause, { onPause?.invoke() }, enabled = onPause != null)
            PillButton(stringResource(R.string.game_cancel), Icons.Filled.Close, { onCancel?.invoke() }, kind = ButtonKind.DESTRUCTIVE, enabled = onCancel != null)
        }
    }
}
