package app.gameport.core.ports

import app.gameport.core.model.InstallStep

/** Whether the page and the card of a port offer to give its install up: not while Android installs it, unless it waits for the confirmation, nor while its files are placed. */
val PortInstallState.canCancel: Boolean
    get() = when (this) {
        is PortInstallState.Installing -> step == InstallStep.AWAITING_CONFIRMATION
        PortInstallState.PlacingData, is PortInstallState.Failed -> false
        else -> true
    }

/** The state as a card shows it, to the whole percent and without the speed, so that a list is only drawn again when a card changes. */
fun PortInstallState.forCard(): PortInstallState = when (this) {
    is PortInstallState.Downloading -> copy(progress = wholePercent(progress), bytesPerSecond = 0L)
    is PortInstallState.Installing -> copy(progress = wholePercent(progress))
    is PortInstallState.FetchingData -> copy(progress = wholePercent(progress), bytesPerSecond = 0L)
    is PortInstallState.CopyingData -> copy(progress = wholePercent(progress))
    else -> this
}

/** The middle of the percent [progress] is in, which reads back as that percent; nothing stays nothing. */
private fun wholePercent(progress: Float): Float = if (progress <= 0f) 0f else ((progress * 100).toInt() + 0.5f) / 100f
