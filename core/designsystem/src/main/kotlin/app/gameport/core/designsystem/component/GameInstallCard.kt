package app.gameport.core.designsystem.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.R
import app.gameport.core.model.ExtraPlanItem
import app.gameport.core.model.InstallStage
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep
import app.gameport.core.model.SpeedUnit
import app.gameport.core.model.stage

/** How many of the extra content still to come are named in the card; the rest are counted. */
private const val EXTRAS_SHOWN = 2

/** The steps an install goes through, with the current one highlighted, what it is doing, and its progress: the same on the page of a game and on the downloads page. */
@Composable
fun GameInstallCard(state: InstallState, speedUnit: SpeedUnit, extras: List<ExtraPlanItem>, onCancel: (() -> Unit)?, onPause: (() -> Unit)? = null, onReopen: (() -> Unit)? = null) {
    val stage = state.stage ?: return
    // Where each extra content stands: the ones in the game's download are in place when the game is downloaded, the others are fetched one after the other once it is installed.
    val rows = extraStands(extras, stage, (state as? InstallState.ExtraContent)?.index)
    val inPlace = rows.count { it.second == Stand.DONE }
    val pending = rows.filter { it.second != Stand.DONE }
    val shown = pending.take(EXTRAS_SHOWN)
    val extra = state as? InstallState.ExtraContent
    val gameInPlace = extra != null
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
            downloading != null && !downloading.verifying -> stringResource(R.string.install_card_downloading)
            gameInPlace -> stringResource(R.string.install_card_extra)
            else -> installStatusText(state, speedUnit).orEmpty()
        },
        info = if (downloading != null && !downloading.verifying && downloading.bytesPerSecond > 0) {
            listOfNotNull(speedText(downloading.bytesPerSecond, speedUnit), downloading.etaSeconds?.let { etaText(it) }).joinToString(" · ")
        } else null,
        steps = { StageTabs(stage) },
        attention = (state as? InstallState.Installing)?.step == InstallStep.AWAITING_CONFIRMATION,
        progress = overall,
        // Without the plan of the extra content (the downloads page does not follow it), the one being put in place is still named.
        lines = listOf(game) + others.ifEmpty { listOfNotNull(extra?.let { PanelLine(it.name, Stand.ACTIVE, it.progress, "${(it.progress * 100).toInt()}%", Icons.Filled.Extension) }) },
        note = if (inPlace > 0 || more > 0) {
            listOfNotNull(
                if (inPlace > 0) stringResource(R.string.install_extras_in_place, inPlace) else null,
                if (more > 0) stringResource(R.string.install_extras_more, more) else null,
            ).joinToString(" · ")
        } else null,
    ) {
        // The confirmation first, only while Android waits for it; a pause only where there is something to pause; the cancel stays, greyed when this step cannot be given up.
        if (state is InstallState.Installing && onReopen != null) {
            PillButton(stringResource(R.string.install_card_reopen), Icons.Filled.OpenInNew, onReopen, kind = ButtonKind.PRIMARY, height = PanelButtonHeight)
        }
        if (onPause != null) PillButton(stringResource(R.string.install_card_pause), Icons.Filled.Pause, onPause, height = PanelButtonHeight)
        PillButton(stringResource(R.string.install_card_cancel), Icons.Filled.Close, { onCancel?.invoke() }, kind = ButtonKind.DESTRUCTIVE, enabled = onCancel != null, height = PanelButtonHeight)
    }
}

/**
 * The card of an install of a game that stopped on the way: the step it stopped at in red, what was in place by then, why, and the [actions] to get out of it.
 */
@Composable
fun GameFailedCard(stage: InstallStage, extras: List<ExtraPlanItem>, message: String, actions: @Composable () -> Unit) {
    val downloading = stage == InstallStage.DOWNLOAD
    val game = PanelLine(stringResource(R.string.install_game), if (downloading) Stand.FAILED else Stand.DONE, progress = 1f)
    val others = extraStands(extras, stage, null).take(EXTRAS_SHOWN).map { (item, stand) ->
        PanelLine(item.name, stand, progress = 1f.takeIf { stand == Stand.DONE }, icon = Icons.Filled.Extension)
    }
    InstallPanel(
        title = stringResource(
            when (stage) {
                InstallStage.DOWNLOAD -> R.string.install_failed_download
                InstallStage.PATCH -> R.string.install_failed_patch
                InstallStage.INSTALL -> R.string.install_failed_install
                InstallStage.FINISH -> R.string.install_failed_finish
            },
        ),
        steps = { StageTabs(stage, failed = true) },
        progress = (stage.ordinal + 1f) / InstallStage.entries.size,
        lines = listOf(game) + others,
        note = message,
        failed = true,
        actions = actions,
    )
}
