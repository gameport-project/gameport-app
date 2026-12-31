package app.gameport.feature.game

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.InstallPanel
import app.gameport.core.designsystem.component.PanelLine
import app.gameport.core.designsystem.component.StageTabs
import app.gameport.core.designsystem.component.etaText
import app.gameport.core.designsystem.component.speedText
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
@Composable
internal fun InstallCard(state: InstallState, speedUnit: SpeedUnit, extras: List<ExtraPlanItem>, onCancel: (() -> Unit)?, onPause: (() -> Unit)? = null, onReopen: (() -> Unit)? = null) {
    val stage = state.stage ?: return
    // Where each extra content stands: the ones in the game's download are in place when the game is downloaded, the others are fetched one after the other once it is installed.
    val rows = extraStands(extras, stage, (state as? InstallState.ExtraContent)?.index)
    val inPlace = rows.count { it.second == Stand.DONE }
    val pending = rows.filter { it.second != Stand.DONE }
    val shown = pending.take(EXTRAS_SHOWN)
    val gameInPlace = state is InstallState.ExtraContent
    val downloading = state as? InstallState.Downloading
    val extraProgress = (state as? InstallState.ExtraContent)?.progress
    val overall = downloading?.progress ?: (state as? InstallState.Installing)?.takeIf { it.step == InstallStep.COPYING }?.progress ?: extraProgress
    // The game, then the extra content: the game is greyed once it is in place.
    val game = PanelLine(
        stringResource(R.string.install_game), if (gameInPlace) Stand.DONE else Stand.ACTIVE,
        progress = if (gameInPlace) null else overall, status = if (gameInPlace || overall == null) null else "${(overall * 100).toInt()}%", dimmed = gameInPlace,
    )
    val withGame = stringResource(R.string.install_extra_with_game)
    val others = shown.map { (item, stand) ->
        val progress = if (stand == Stand.ACTIVE) extraProgress else null
        PanelLine(
            item.name, stand, progress = progress,
            status = progress?.let { "${(it * 100).toInt()}%" } ?: withGame.takeIf { stand != Stand.ACTIVE && item.withGame },
            icon = Icons.Filled.Extension,
        )
    }
    val more = pending.size - shown.size
    InstallPanel(
        title = when {
            downloading != null && !downloading.verifying -> stringResource(R.string.game_downloading_title)
            gameInPlace -> stringResource(R.string.game_extra_title)
            else -> installStatusText(state, speedUnit).orEmpty()
        },
        info = if (downloading != null && !downloading.verifying && downloading.bytesPerSecond > 0) {
            listOfNotNull(speedText(downloading.bytesPerSecond, speedUnit), downloading.etaSeconds?.let { etaText(it) }).joinToString(" · ")
        } else null,
        steps = { StageTabs(stage) },
        progress = overall,
        lines = listOf(game) + others,
        note = if (inPlace > 0 || more > 0) {
            listOfNotNull(
                if (inPlace > 0) stringResource(R.string.install_extras_in_place, inPlace) else null,
                if (more > 0) stringResource(R.string.install_extras_more, more) else null,
            ).joinToString(" · ")
        } else null,
    ) {
        // The confirmation first, only while Android waits for it; the two others stay for the whole install, greyed when they cannot be used in this step.
        if (state is InstallState.Installing && onReopen != null) {
            PillButton(stringResource(R.string.game_reopen_confirmation), Icons.Filled.OpenInNew, onReopen, kind = ButtonKind.PRIMARY)
        }
        PillButton(stringResource(R.string.game_pause), Icons.Filled.Pause, { onPause?.invoke() }, enabled = onPause != null)
        PillButton(stringResource(R.string.game_cancel), Icons.Filled.Close, { onCancel?.invoke() }, kind = ButtonKind.DESTRUCTIVE, enabled = onCancel != null)
    }
}
