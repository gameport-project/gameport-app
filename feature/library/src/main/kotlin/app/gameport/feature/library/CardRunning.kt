package app.gameport.feature.library

import androidx.compose.runtime.Immutable
import app.gameport.core.model.CompatLevel
import app.gameport.core.model.InstallState
import app.gameport.core.model.InstallStep

/** Where the work on a game stands, as far as its card tells it apart. [CHOICE]: it waits for an answer the game's page asks for. */
enum class RunningStage { QUEUED, DOWNLOADING, PATCHING, INSTALLING, FINISHING, CHOICE, FAILED }

/** What a card says of the work on its game: nothing finer than the whole percent, so that a download does not redraw the pages all along. */
data class CardRunning(
    val stage: RunningStage,
    val percent: Int? = null,
    /** The work is a patch of the installed game. */
    val repatch: Boolean = false,
    /** Android waits for a confirmation whose window was closed: the install can be given up. */
    val waitingForConfirmation: Boolean = false,
)

/** This state as a card tells it, or null when there is nothing under way nor failed. */
internal fun InstallState.toCardRunning(repatch: Boolean, hasConfirmationWindow: () -> Boolean): CardRunning? = when (this) {
    InstallState.Queued -> CardRunning(RunningStage.QUEUED, repatch = repatch)
    is InstallState.Downloading -> CardRunning(RunningStage.DOWNLOADING, (progress * 100).toInt(), repatch)
    InstallState.Patching -> CardRunning(RunningStage.PATCHING, repatch = repatch)
    is InstallState.Installing -> CardRunning(
        RunningStage.INSTALLING, (progress * 100).toInt().takeIf { it > 0 }, repatch,
        waitingForConfirmation = step == InstallStep.AWAITING_CONFIRMATION && !hasConfirmationWindow(),
    )
    InstallState.Finishing -> CardRunning(RunningStage.FINISHING, repatch = repatch)
    is InstallState.ChoosingVersion, is InstallState.ChoosingDuplicate -> CardRunning(RunningStage.CHOICE, repatch = repatch)
    is InstallState.Failed -> CardRunning(RunningStage.FAILED, repatch = repatch)
    else -> null
}

/** All that the cover of one game shows, out of the state of the page: a cover is drawn again only when its own entry changes. */
@Immutable
internal data class CellState(
    val installed: Boolean,
    val running: CardRunning?,
    val compat: CompatLevel?,
    val patchToApply: Boolean,
    val updatable: Boolean,
    val updating: Boolean,
    val incompatible: Boolean,
    val attention: Boolean,
    val question: Boolean,
    val playedAt: Long?,
    val showName: Boolean,
    val hoverFace: Boolean,
)

internal fun LibraryUiState.Content.cell(appId: Int): CellState = CellState(
    installed = appId in installedIds,
    running = running[appId],
    compat = compat[appId],
    patchToApply = appId in patchToApply,
    updatable = appId in updatable,
    updating = appId in updating,
    incompatible = appId in incompatibleIds,
    attention = appId in attention,
    question = appId in questions,
    playedAt = playedAt[appId],
    showName = appearance.coverTitles,
    hoverFace = appearance.heroBanner,
)
