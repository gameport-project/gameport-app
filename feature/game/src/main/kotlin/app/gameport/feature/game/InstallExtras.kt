package app.gameport.feature.game

import app.gameport.core.model.InstallStage
import app.gameport.core.model.InstallState

/**
 * A patch or an update of a game that is already installed goes through the same steps as an install, and shows in the same card: this says which step of an install it is at.
 * Without a figure for the download yet, it counts as at the start of it.
 */
internal fun Repatch.Running.asInstallState(): InstallState = when (stage) {
    RepatchStage.QUEUED -> InstallState.Queued
    RepatchStage.DOWNLOADING -> InstallState.Downloading(progress = fraction ?: 0f, bytesPerSecond = bytesPerSecond)
    RepatchStage.PATCHING -> InstallState.Patching
    RepatchStage.INSTALLING -> InstallState.Installing(step = step ?: app.gameport.core.model.InstallStep.WORKING)
}
